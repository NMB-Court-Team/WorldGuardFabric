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
import net.astrorbits.fawe.guard.RegionEditGuard
import net.astrorbits.worldguard.WorldGuardFabricMain

/**
 * FastAsyncWorldEdit 的区域写入闸门。
 *
 * FAWE 在真正写入方块之前会逐个调用本类的 [allows]；返回 `false` 的方块会被丢弃，因此
 * 所有 WorldEdit 命令（`//set`、`//replace`、笔刷、粘贴等）都会自动遵守区域规则，不需要
 * 逐个命令改写。
 *
 * 判定顺序与 [com.sk89q.worldguard.fabric.listener.RegionProtectionListener] 保持一致：
 * 未初始化或世界未启用区域时放行；有绕过权限的玩家放行；其余按区域 `build` 权限判定。
 * 本类不发拒绝消息，因为一次 `//set` 会触发几万个方块判定，逐条发消息没有意义；消息由
 * 命令层与事件层负责。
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
        return platform.regionContainer.createQuery().testBuild(location, associable, Flags.BUILD)
    }

    /**
     * 把 WorldEdit 的 actor 转成本模组的 [LocalPlayer]。
     *
     * FAWE 自己的命令传进来的是 `CoreMcPlayer`，本模组的命令传进来的是 [FabricPlayer]；
     * 还有一部分命令链路会把玩家包成 WorldEdit 内部的 `PlayerProxy`（包私有类，无法直接
     * 解包），这种 actor 只能按 UUID 回查在线玩家。其它 actor（控制台、命令方块、区域）
     * 没有玩家身份，按非成员处理。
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
