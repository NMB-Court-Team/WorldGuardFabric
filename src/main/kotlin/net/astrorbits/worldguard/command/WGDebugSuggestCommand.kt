package net.astrorbits.worldguard.command

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.StringArgumentType
import net.astrorbits.worldguard.actor.FabricActors
import net.astrorbits.worldguard.bootstrap.WGBootstrap
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.network.chat.Component

/**
 * `/wgdebug suggest <命令>`：把补全引擎的结果打印出来。
 *
 * 这个命令让补全逻辑可以在没有客户端的情况下被自动化测试断言（服务端拿不到客户端的
 * 补全请求，但引擎本身是纯函数）。
 */
object WGDebugSuggestCommand {

    private const val PERMISSION = "worldguard.debug.suggest"

    /**
     * 注册调试命令；同名根已被占用时跳过。
     */
    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        if (dispatcher.root.getChild("wgdebug") != null) {
            return
        }

        dispatcher.register(
            Commands.literal("wgdebug").then(
                Commands.literal("suggest").then(
                    Commands.argument("args", StringArgumentType.greedyString()).executes { ctx ->
                        val raw = StringArgumentType.getString(ctx, "args")
                        run(ctx.source, raw)
                    }
                )
            )
        )
    }

    /**
     * 执行补全并输出；返回候选数量。
     *
     * 命令行的尾随空格会被 Brigadier 的贪婪字符串参数吃掉，因此支持用 `|` 显式标记光标位置：
     * `/wgdebug suggest rg |` 等价于在 `rg ` 之后按 Tab。
     * 子命令按 [WGCommandsManager.isVisible] 过滤。命令管理器尚未创建时，子命令全部显示。
     * 来源没有 `worldguard.debug.suggest` 时返回 0。
     */
    private fun run(source: CommandSourceStack, raw: String): Int {
        val actor = FabricActors.fromSource(source)
        if (!actor.hasPermission(PERMISSION)) {
            source.sendFailure(Component.literal("You do not have permission to use this command."))
            return 0
        }

        val marker = raw.indexOf('|')
        val head = if (marker >= 0) raw.substring(0, marker) else raw

        val tokens = WGTokens.tokenize(head)
        val root = tokens.firstOrNull()
        if (root == null) {
            source.sendFailure(Component.literal("Usage: /wgdebug suggest <command line, use | for the cursor>"))
            return 0
        }

        val manager = WGBootstrap.commandsOrNull()
        val result = WGCompletionEngine.suggest(root, head, actor, subcommandVisible = { alias ->
            manager?.isVisible(root, alias, actor) ?: true
        })
        for (line in WGCompletionEngine.describe(result)) {
            actor.printRaw(line)
        }
        return result.candidates.size
    }
}
