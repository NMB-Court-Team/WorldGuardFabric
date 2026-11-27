package net.astrorbits.worldguard.command

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.StringArgumentType
import net.astrorbits.worldguard.WorldGuardFabricMain
import net.astrorbits.worldguard.actor.FabricActors
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands

/**
 * 为每个 legacy 根命令（region / worldguard / …）注册一个 Brigadier 根节点。
 *
 * 参数统一用"贪婪字符串 + 自行切词"：legacy 命令的 flag 可以出现在任意位置，
 * 值里还可以带空格，结构化语法树无法忠实表达，补全改用 SuggestionProvider 承担。
 */
object WGCommandRoots {

    /**
     * 注册全部根命令。
     *
     * <p>根命令对当前来源不可见时，该来源的 Tab 补全里不出现，直接执行也会被拒绝。
     * 没有子命令时看该方法的 `@CommandPermissions`；没有这注解则所有来源都能看见。
     * 有子命令时，根方法可用且至少一个子命令可用才出现。判定失败时仍显示该命令。</p>
     *
     * @param dispatcher Brigadier 分发器
     * @param manager 命令管理器
     */
    fun register(dispatcher: CommandDispatcher<CommandSourceStack>, manager: WGCommandsManager) {
        val roots = manager.methods[null]?.keys?.toSortedSet() ?: return
        if (roots.isEmpty()) {
            WorldGuardFabricMain.LOGGER.warn("No WorldGuard command roots were registered.")
            return
        }

        for (root in roots) {
            if (root.isEmpty()) {
                continue
            }
            if (dispatcher.root.getChild(root) != null) {
                WorldGuardFabricMain.LOGGER.warn("Command /{} is already taken by another mod; WorldGuard will not override it.", root)
                continue
            }

            val provider = WGSuggestionProviders(root, manager)
            val node = Commands.literal(root)
                .requires { source -> manager.isVisible(root, null, FabricActors.fromSource(source)) }
                .executes { ctx -> WGCommandRunner.execute(manager, root, "", ctx.source) }
                .then(
                    Commands.argument("args", StringArgumentType.greedyString())
                        .suggests(provider)
                        .executes { ctx ->
                            WGCommandRunner.execute(manager, root, StringArgumentType.getString(ctx, "args"), ctx.source)
                        }
                )

            dispatcher.register(node)
        }

        WorldGuardFabricMain.LOGGER.info("Registered WorldGuard command roots: {}", roots.joinToString(", "))
    }
}
