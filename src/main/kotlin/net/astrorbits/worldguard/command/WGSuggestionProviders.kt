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
 * Brigadier 侧只做三件事：取整行文本、调引擎、用 `createOffset` 把替换区间移到当前 token。
 */
class WGSuggestionProviders(private val root: String) : SuggestionProvider<CommandSourceStack> {

    override fun getSuggestions(
        context: com.mojang.brigadier.context.CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder
    ): CompletableFuture<Suggestions> {
        val input = builder.input
        val cursor = builder.start + builder.remaining.length
        val head = if (cursor <= input.length) input.substring(0, cursor) else input

        val result = try {
            val actor = FabricActors.fromSource(context.source)
            WGCompletionEngine.suggest(root, head, actor)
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
