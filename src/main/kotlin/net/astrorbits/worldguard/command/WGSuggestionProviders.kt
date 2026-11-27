package net.astrorbits.worldguard.command

import com.mojang.brigadier.suggestion.SuggestionProvider
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.astrorbits.worldguard.WorldGuardFabricMain
import net.astrorbits.worldguard.actor.FabricActors
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.chat.Component
import java.util.concurrent.CompletableFuture

/**
 * 把一个 legacy 根命令的补全请求转交给 [WGCompletionEngine]。
 *
 * Brigadier 侧取整行文本、按命令权限过滤子命令、调引擎，再用 `createOffset` 把替换区间移到当前 token。
 * 子命令没有 `@CommandPermissions` 时仍会出现。计算补全抛出 `Exception` 时记录警告并返回空补全。
 */
class WGSuggestionProviders(
    private val root: String,
    private val manager: WGCommandsManager
) : SuggestionProvider<CommandSourceStack> {

    override fun getSuggestions(
        context: com.mojang.brigadier.context.CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder
    ): CompletableFuture<Suggestions> {
        val input = builder.input
        val cursor = builder.start + builder.remaining.length
        val head = if (cursor <= input.length) input.substring(0, cursor) else input

        val result = try {
            val actor = FabricActors.fromSource(context.source)
            WGCompletionEngine.suggest(root, head, actor, subcommandVisible = { alias ->
                manager.isVisible(root, alias, actor)
            })
        } catch (e: Exception) {
            WorldGuardFabricMain.LOGGER.warn("Failed to compute completions for /{}: {}", root, e.message)
            return builder.buildFuture()
        }

        val offsetBuilder = builder.createOffset(result.start)
        for (candidate in result.candidates) {
            offsetBuilder.suggest(candidate.text, Component.literal(candidate.tooltip))
        }
        return offsetBuilder.buildFuture()
    }
}
