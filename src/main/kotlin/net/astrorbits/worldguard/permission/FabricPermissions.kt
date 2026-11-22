package net.astrorbits.worldguard.permission

import com.sk89q.worldedit.extension.platform.Actor
import net.astrorbits.worldguard.WorldGuardFabricMain

/**
 * WorldGuard 权限判定的统一入口。
 *
 * 真正的判定在 [com.sk89q.worldguard.fabric.FabricPermissionsProvider] 里：
 * 先查 Fabric 权限 API，未定义时回落到原版 OP 等级 ≥ 2。
 * 这里只负责调试开关，避免每个调用点各写一份日志。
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
