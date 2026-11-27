package net.astrorbits.worldguard.command

import com.sk89q.minecraft.util.commands.CommandPermissions
import com.sk89q.minecraft.util.commands.CommandsManager
import com.sk89q.worldedit.extension.platform.Actor
import com.sk89q.worldguard.fabric.FabricPermissionsProvider
import net.astrorbits.worldguard.WorldGuardFabricMain
import net.astrorbits.worldguard.permission.FabricPermissions
import java.lang.reflect.Method

/**
 * WorldGuard 的 legacy 命令管理器。
 *
 * 权限判定走 Fabric。上游的 `CommandsManager#hasPermission(Method, Actor)` 是 protected，
 * 补全和根命令是否出现都要按方法过滤，因此这里提供公开入口。
 */
class WGCommandsManager : CommandsManager<Actor>() {

    override fun hasPermission(player: Actor, permission: String): Boolean =
        FabricPermissions.hasPermission(player, permission)

    /**
     * 判断某个命令方法对当前 Actor 是否可用。
     *
     * 方法没有 `@CommandPermissions` 时返回 `true`。有注解时，任一节点通过即返回 `true`。
     *
     * @param method 命令方法
     * @param player 命令来源
     * @return 该方法对来源可用时返回 `true`
     */
    fun hasPermissionFor(method: Method, player: Actor): Boolean = super.hasPermission(method, player)

    /**
     * 判断补全里是否应出现这条命令。
     *
     * @param root 根命令名，与注册时的别名一致，大小写不敏感
     * @param subcommand 子命令别名；根命令本身传 `null`
     * @param actor 命令来源
     * @return 应出现时返回 `true`。单个方法没有 `@CommandPermissions` 时，该方法对所有来源算作可用。
     * 查询根命令且它没有子命令时，结果就是根方法是否可用。
     * 查询根命令且它有子命令时，根方法可用且至少一个子命令可用才返回 `true`，否则返回 `false`。
     * 查询子命令时，结果就是该子命令方法是否可用。
     * 根命令没有对应方法，或子命令别名不在命令表里时返回 `true`。
     * 判定抛出 [RuntimeException] 时返回 `true`，并记一条警告。
     */
    fun isVisible(root: String, subcommand: String?, actor: Actor): Boolean {
        return try {
            checkVisible(root, subcommand, actor)
        } catch (e: RuntimeException) {
            WorldGuardFabricMain.LOGGER.warn(
                "Permission filter failed for /{} {}; showing the command.",
                root,
                subcommand ?: "",
                e
            )
            true
        }
    }

    /**
     * 把已注册命令上的 `@CommandPermissions`，以及不在注解里的固定节点，交给权限桥登记。
     *
     * 带区域 id 的节点要等区域存在才能确定，这里不登记那些动态节点。
     *
     * @param provider 权限桥
     */
    fun registerPermissions(provider: FabricPermissionsProvider) {
        val seen = LinkedHashSet<String>()
        for (map in methods.values) {
            for (method in map.values) {
                val annotation = method.getAnnotation(CommandPermissions::class.java) ?: continue
                for (permission in annotation.value) {
                    if (seen.add(permission)) {
                        provider.registerPermission(permission)
                    }
                }
            }
        }
        for (permission in FIXED_PERMISSIONS) {
            if (seen.add(permission)) {
                provider.registerPermission(permission)
            }
        }
    }

    private fun checkVisible(root: String, subcommand: String?, actor: Actor): Boolean {
        val rootMethod = lookup(null, root) ?: return true
        if (subcommand == null) {
            val children = methods[rootMethod]
            if (children.isNullOrEmpty()) {
                return hasPermissionFor(rootMethod, actor)
            }
            if (!hasPermissionFor(rootMethod, actor)) {
                return false
            }
            return children.values.any { hasPermissionFor(it, actor) }
        }
        val child = lookup(rootMethod, subcommand) ?: return true
        return hasPermissionFor(child, actor)
    }

    private fun lookup(parent: Method?, name: String): Method? {
        val map = methods[parent] ?: return null
        map[name]?.let { return it }
        return map.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
    }

    private companion object {
        val FIXED_PERMISSIONS = listOf(
            "worldguard.region.define",
            "worldguard.region.claim",
            "worldguard.region.load",
            "worldguard.region.save",
            "worldguard.region.migratedb",
            "worldguard.region.migrateuuid",
            "worldguard.region.migrateheights",
            "worldguard.region.unlimited",
            "worldguard.region.list",
            "worldguard.region.list.own",
            "worldguard.region.wand",
            "worldguard.region.toggle-bypass",
            "worldguard.god",
            "worldguard.god.other",
            "worldguard.god.override-regions",
            "worldguard.heal",
            "worldguard.heal.other",
            "worldguard.slay",
            "worldguard.slay.other",
            "worldguard.notify",
            "worldguard.auto-invincible",
            "worldguard.group.wg-invincible",
            "worldguard.group.wg-amphibious",
            "worldguard.chest-protection.override",
            "worldguard.override.chest-protection",
            "worldguard.override.potions",
            "worldguard.report.pastebin",
            "worldguard.debug.suggest"
        )
    }
}
