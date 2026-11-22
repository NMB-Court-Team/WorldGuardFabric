package net.astrorbits.worldguard.move

import com.sk89q.worldedit.util.Location
import com.sk89q.worldguard.fabric.FabricPlayer
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform
import com.sk89q.worldguard.fabric.util.FabricWorlds
import com.sk89q.worldguard.session.MoveType
import net.astrorbits.worldguard.WorldGuardFabricMain
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Relative
import net.minecraft.world.entity.animal.equine.AbstractHorse
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * 把原生玩家的移动喂给 WorldGuard 会话。
 *
 * <p>上游通过 `PlayerMoveEvent` 驱动 `Session#testMoveTo`，Fabric 没有等价事件，
 * 因此改为每个服务端 tick 采样一次方块坐标（`use-player-move-event` 关闭时整段跳过）：只有方块坐标变化时才判定，
 * 免去在同一个方块内抖动造成的重复查询。判定返回非空位置时表示该次移动被拒绝，
 * 此时把玩家送回该位置（与原版"顶回去"的语义一致）。</p>
 */
object FabricMoveBridge {

    /** 每个玩家上一次所在的方块坐标。 */
    private val lastBlocks = ConcurrentHashMap<UUID, BlockPos>()

    /**
     * 每 tick 调用的移动采样入口。
     */
    fun tick() {
        val server = FabricWorldGuardPlatform.currentServer() ?: return
        val platform = runCatching { FabricWorldGuardPlatform.instance() }.getOrNull() ?: return
        val manager = platform.sessionManager
        if (!platform.configurationManager.usePlayerMove) {
            return
        }

        for (player in server.playerList.players) {
            val world = FabricWorlds.of(player.level()) ?: continue

            val current = player.blockPosition()
            val previous = lastBlocks.put(player.uuid, current)
            if (previous == null || previous == current) {
                continue
            }

            val localPlayer = FabricPlayer.wrap(player)
            val moveType = when {
                player.isFallFlying -> MoveType.GLIDE
                player.isSwimming -> MoveType.SWIM
                player.vehicle is AbstractHorse -> MoveType.RIDE
                else -> MoveType.MOVE
            }
            val target = Location(world, player.x, player.y, player.z)
            val override = try {
                val session = manager.get(localPlayer)
                session.testMoveTo(localPlayer, target, moveType)
            } catch (e: RuntimeException) {
                WorldGuardFabricMain.LOGGER.warn("Failed to evaluate region move for ${player.uuid}.", e)
                null
            }
            if (override != null) {
                pushBack(player, override)
            }
        }
    }

    /**
     * 玩家加入时记录初始方块坐标，避免第一次移动被当作跨区域。
     *
     * @param player 原生玩家
     */
    fun onJoin(player: ServerPlayer) {
        lastBlocks[player.uuid] = player.blockPosition()
    }

    /**
     * 玩家重生后复位会话，并按重生点做一次强制判定。
     *
     * @param newPlayer 重生后的玩家实体
     */
    fun onRespawn(newPlayer: ServerPlayer) {
        val localPlayer = FabricPlayer.wrap(newPlayer)
        val session = runCatching { FabricWorldGuardPlatform.instance().sessionManager.get(localPlayer) }.getOrNull() ?: return
        runCatching { session.resetState(localPlayer) }
        lastBlocks[newPlayer.uuid] = newPlayer.blockPosition()

        val world = FabricWorlds.of(newPlayer.level()) ?: return
        val override = runCatching {
            session.testMoveTo(localPlayer, Location(world, newPlayer.x, newPlayer.y, newPlayer.z), MoveType.RESPAWN, true)
        }.getOrNull()
        if (override != null) {
            pushBack(newPlayer, override)
        }
    }

    /**
     * 玩家切换维度后复位会话，并按新位置做一次强制判定。
     *
     * @param player 切换后的玩家实体
     */
    fun onLevelChange(player: ServerPlayer) {
        onRespawn(player)
    }

    /**
     * 玩家断开前做最后一次判定并释放会话。
     *
     * @param player 原生玩家
     */
    fun onDisconnect(player: ServerPlayer) {
        lastBlocks.remove(player.uuid)
        val localPlayer = FabricPlayer.wrap(player)
        val session = runCatching {
            FabricWorldGuardPlatform.instance().sessionManager.getIfPresent(localPlayer)
        }.getOrNull() ?: return

        val world = FabricWorlds.of(player.level())
        if (world != null) {
            runCatching {
                session.testMoveTo(localPlayer, Location(world, player.x, player.y, player.z), MoveType.OTHER_CANCELLABLE)
            }
        }
        runCatching { session.uninitialize(localPlayer) }
    }

    /**
     * 把玩家送回被拒绝前的位置。
     *
     * <p>玩家在载具上时先下马，避免载具把玩家继续带进区域。</p>
     *
     * @param player 原生玩家
     * @param target 判定返回的目标位置
     */
    private fun pushBack(player: ServerPlayer, target: Location) {
        val level: ServerLevel = player.level()
        val vehicle = player.vehicle
        if (vehicle != null) {
            player.stopRiding()
            vehicle.ejectPassengers()
            vehicle.setDeltaMovement(0.0, 0.0, 0.0)
        }
        player.teleportTo(
            level,
            target.blockX + 0.5,
            target.blockY.toDouble(),
            target.blockZ + 0.5,
            emptySet<Relative>(),
            player.yRot,
            player.xRot,
            false,
        )
        // 推回后重置会话，让 lastValid/lastRegionSet 记住新的落点；否则下一次跨边界
        // 仍会以推回前的旧位置为基准，玩家会被反复拉回同一个点。
        resetSession(player)
    }

    /**
     * 让会话在新位置重新初始化。
     *
     * @param player 原生玩家
     */
    private fun resetSession(player: ServerPlayer) {
        val platform = runCatching { FabricWorldGuardPlatform.instance() }.getOrNull() ?: return
        val localPlayer = FabricPlayer.wrap(player)
        val session = runCatching { platform.sessionManager.getIfPresent(localPlayer) }.getOrNull() ?: return
        // 复位会把 bypass 状态恢复成 disable-bypass-by-default，这里保留玩家当前的切换结果。
        val bypassDisabled = session.hasBypassDisabled()
        runCatching { session.resetState(localPlayer) }
            .onFailure { WorldGuardFabricMain.LOGGER.warn("Failed to reset the WorldGuard session after a push back.", it) }
        runCatching { session.setBypassDisabled(bypassDisabled) }
    }
}
