package net.astrorbits.worldguard.command

import com.sk89q.minecraft.util.commands.CommandsManager
import com.sk89q.worldedit.extension.platform.Actor
import net.astrorbits.worldguard.permission.FabricPermissions
import java.lang.reflect.Method

/**
 * WorldGuard 的 legacy 命令管理器，唯一改动是把权限判定接到 Fabric。
 *
 * 上游的 `CommandsManager#hasPermission(Method, Actor)` 是 protected，补全需要按方法过滤，
 * 因此这里暴露一个公开包装。
 */
class WGCommandsManager : CommandsManager<Actor>() {

    override fun hasPermission(player: Actor, permission: String): Boolean =
        FabricPermissions.hasPermission(player, permission)

    /**
     * 判断某个命令方法对当前 Actor 是否可用（考虑 `@CommandPermissions`）。
     */
    fun hasPermissionFor(method: Method, player: Actor): Boolean = super.hasPermission(method, player)
}
