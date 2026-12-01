package net.astrorbits.worldguard.guard

import com.sk89q.worldedit.coremc.internal.CoreMcPlayer
import com.sk89q.worldedit.extension.platform.Actor
import com.sk89q.worldedit.math.BlockVector3
import com.sk89q.worldedit.util.Location
import com.sk89q.worldedit.world.World
import com.sk89q.worldguard.LocalPlayer
import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.domains.Association
import com.sk89q.worldguard.fabric.FabricPlayer
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform
import com.sk89q.worldguard.protection.association.Associables
import com.sk89q.worldguard.protection.flags.Flags
import com.sk89q.worldguard.protection.flags.StateFlag
import net.astrorbits.fawe.guard.RegionEditGuard
import net.astrorbits.worldguard.WorldGuardFabricMain
import net.astrorbits.worldguard.flags.FabricFlags

/**
 * FastAsyncWorldEdit 的区域写入闸门。
 *
 * FAWE 在方块入队前逐个调用 [allows]。返回 false 的方块不会写入，命令、笔刷、粘贴和撤销都走这里。
 *
 * 世界未启用区域时放行。玩家拥有绕过权限时整次放行，不看 `worldedit`。否则被写入方块上的
 * `worldedit` 为 deny 时拒绝这次写入；allow 或未设置时仍按 `build` 判定，包括非成员默认不能建造。
 * `worldedit` 的 allow 不能压过 `build`。非玩家不看 `worldedit`，只走 `build`。
 *
 * 本类不逐方块发消息。命令作用域内的玩家拒绝会按原因计数，命令结束时各发一条。
 * 笔刷和其它编辑会话仍执行上述判定，但不计数。
 */
class RegionEditGuardImpl : RegionEditGuard {
    private var announced = false

    override fun allows(world: World, x: Int, y: Int, z: Int, actor: Actor?): Boolean {
        if (!announced) {
            announced = true
            WorldGuardFabricMain.LOGGER.info(
                "FAWE region edit guard is active (world={}, actor={}).",
                world.name,
                actor?.name ?: "none"
            )
        }

        return try {
            allowsChecked(world, BlockVector3.at(x, y, z), actor)
        } catch (e: RuntimeException) {
            // 平台尚未完成装配（例如 FAWE 在服务端启动早期就触发了写入），本次放行；
            // 每个异常都会打印一次警告，方便定位装配顺序问题。
            WorldGuardFabricMain.LOGGER.warn("Region edit guard could not check a block; allowing it.", e)
            true
        }
    }

    /**
     * 执行真正的判定。
     *
     * 玩家且 `worldedit` 为 deny 时拒绝，并在命令作用域内计入 WorldEdit 拒绝。
     * 否则按 `build` 判定；玩家被建造规则拒绝时计入建造拒绝。非玩家的建造拒绝不计数。
     *
     * @param world 目标世界
     * @param position 目标方块坐标
     * @param actor 触发写入的操作者，可能为空
     * @return 是否允许写入
     */
    private fun allowsChecked(world: World, position: BlockVector3, actor: Actor?): Boolean {
        val platform = FabricWorldGuardPlatform.instance()
        val configurationManager = platform.configurationManager ?: return true
        if (!configurationManager.get(world).useRegions) {
            return true
        }

        val localPlayer = toLocalPlayer(actor)
        if (localPlayer != null && platform.sessionManager.hasBypass(localPlayer, world)) {
            return true
        }

        val associable = localPlayer ?: Associables.constant(Association.NON_MEMBER)
        val location = Location(world, position.x + 0.5, position.y + 0.5, position.z + 0.5)
        val query = platform.regionContainer.createQuery()
        if (localPlayer != null
            && query.queryState(location, localPlayer, FabricFlags.WORLDEDIT) == StateFlag.State.DENY
        ) {
            RegionEditNotices.recordWorldEditDenial()
            return false
        }
        val allowed = query.testBuild(location, associable, Flags.BUILD)
        if (!allowed && localPlayer != null) {
            RegionEditNotices.recordBuildDenial()
        }
        return allowed
    }

    /**
     * 把 WorldEdit 的 actor 转成本模组的 [LocalPlayer]。
     *
     * FAWE 自己的命令传进来的是 `CoreMcPlayer`，本模组的命令传进来的是 [FabricPlayer]；
     * 还有一部分命令链路会把玩家包成 WorldEdit 内部的 `PlayerProxy`（包私有类，无法直接
     * 解包），这种 actor 只能按 UUID 回查在线玩家。控制台、命令方块等没有在线玩家身份的
     * 对象按非成员处理。
     *
     * @param actor WorldEdit 的 actor
     * @return 玩家，无法转换时返回 `null`
     */
    private fun toLocalPlayer(actor: Actor?): LocalPlayer? {
        when (actor) {
            null -> return null
            is LocalPlayer -> return actor
            is CoreMcPlayer -> return FabricPlayer.wrap(actor.player)
        }

        val server = FabricWorldGuardPlatform.currentServer() ?: return null
        val uuid = try {
            actor.uniqueId
        } catch (e: RuntimeException) {
            return null
        }
        val player = server.playerList.getPlayer(uuid) ?: return null
        return FabricPlayer.wrap(player)
    }
}
