package net.astrorbits.worldguard.move

import com.sk89q.worldedit.util.Location
import com.sk89q.worldguard.fabric.FabricBoundaryEffects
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
 * <p>走路、鞘翅、游泳和骑马每个服务端 tick 采样一次方块坐标。
 * `use-player-move-event` 关闭时这段采样跳过。只有方块坐标变化时才判定。
 * 判定返回非空位置时，把玩家送回该位置。</p>
 *
 * <p>末影珍珠、紫颂果、下界传送门、末地传送门、末地折跃门，以及命令和模组调用的玩家传送，
 * 在 `use-player-teleports` 为 true 时以传送类型做同一次会话测试。
 * 测试拒绝时传送不发生，玩家留在原地，并以当前坐标为拒绝点显示边界粒子。
 * 该点落在实体区域里时，粒子画在最高优先级区域最近的一面；只有全局区域时出现在该坐标。
 * 是否显示由 `use-particle-effects` 决定。
 * 该键为 false 时传送不进入会话。被顶回去的那次传送不再测试，避免来回调用。</p>
 */
object FabricMoveBridge {

    /** 每个玩家上一次所在的方块坐标。 */
    private val lastBlocks = ConcurrentHashMap<UUID, BlockPos>()

    /** 正在把玩家送回拒绝前的位置时为 true，这次传送不再进入会话。 */
    private var restoring = false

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
     * 判断这次传送是否应取消。
     *
     * <p>`use-player-teleports` 为 false，或正在把玩家送回原处时，返回 false。
     * 为 true 时以 [MoveType.TELEPORT] 测试目的地。会话返回替代位置时取消传送，
     * 并以玩家当前坐标为拒绝点显示边界粒子。该点落在实体区域里时，粒子在最高优先级区域最近的一面；
     * 只有全局区域时，粒子出现在该坐标。是否显示由 `use-particle-effects` 决定。
     * 允许时记下目的地方块，避免下一 tick 的移动采样把这次已经允许的传送再当成跨格移动。
     * 查询失败时返回 false，传送照常发生。</p>
     *
     * @param player 玩家
     * @param destination 目的地世界
     * @param x 目的地坐标
     * @param y 目的地坐标
     * @param z 目的地坐标
     * @return 需要取消这次传送时返回 true
     */
    @JvmStatic
    fun deniesOutgoingTeleport(player: ServerPlayer, destination: ServerLevel, x: Double, y: Double, z: Double): Boolean {
        if (restoring || destination.isClientSide) {
            return false
        }
        val platform = runCatching { FabricWorldGuardPlatform.instance() }.getOrNull() ?: return false
        if (!platform.configurationManager.usePlayerTeleports) {
            return false
        }
        val world = FabricWorlds.of(destination) ?: return false
        val localPlayer = FabricPlayer.wrap(player)
        val override = try {
            platform.sessionManager.get(localPlayer)
                .testMoveTo(localPlayer, Location(world, x, y, z), MoveType.TELEPORT)
        } catch (e: RuntimeException) {
            WorldGuardFabricMain.LOGGER.warn("Failed to evaluate a teleport for ${player.uuid}.", e)
            return false
        }
        if (override == null) {
            lastBlocks[player.uuid] = BlockPos.containing(x, y, z)
            return false
        }
        val fromWorld = FabricWorlds.of(player.level())
        if (fromWorld != null) {
            FabricBoundaryEffects.show(player, Location(fromWorld, player.x, player.y, player.z))
        }
        return true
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
        restoring = true
        try {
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
        } finally {
            restoring = false
        }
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
