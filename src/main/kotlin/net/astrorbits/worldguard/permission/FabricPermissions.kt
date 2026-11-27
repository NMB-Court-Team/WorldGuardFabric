package net.astrorbits.worldguard.permission

import com.sk89q.worldedit.extension.platform.Actor
import net.astrorbits.worldguard.WorldGuardFabricMain

/**
 * legacy 命令管理器使用的权限入口。
 *
 * 玩家判定在 [com.sk89q.worldguard.fabric.FabricPermissionsProvider]：
 * 所在世界 `op-permissions` 为真且原版 OP 等级达到 GAMEMASTERS 时直接通过，
 * 否则只接受权限模组对该节点的明确授予。
 * 命令方块和控制台等非玩家来源由 Actor 自己决定，结果恒为 true。
 * 区域、建造和旁路检查直接问 Actor，不经过本对象，也不会打这里的调试日志。
 * `-Dworldguardfabric.debugPermissions=true` 时，本对象输出 Actor 类名、节点和布尔结果。
 */
object FabricPermissions {

    private val debugEnabled = System.getProperty("worldguardfabric.debugPermissions") == "true"

    /**
     * 判断 Actor 是否具备某个权限节点。
     */
    fun hasPermission(actor: Actor, permission: String): Boolean {
        val result = actor.hasPermission(permission)
        if (debugEnabled) {
            WorldGuardFabricMain.LOGGER.info(
                "permission check: actor={} node={} result={}",
                actor.javaClass.simpleName,
                permission,
                result
            )
        }
        return result
    }
}
