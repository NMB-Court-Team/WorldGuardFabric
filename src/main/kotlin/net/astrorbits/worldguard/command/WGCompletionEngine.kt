package net.astrorbits.worldguard.command

import com.sk89q.worldedit.extension.platform.Actor
import com.sk89q.worldguard.protection.flags.BooleanFlag
import com.sk89q.worldguard.protection.flags.EnumFlag
import com.sk89q.worldguard.protection.flags.Flag
import com.sk89q.worldguard.protection.flags.NumberFlag
import com.sk89q.worldguard.protection.flags.RegionGroupFlag
import com.sk89q.worldguard.protection.flags.SetFlag
import com.sk89q.worldguard.protection.flags.StateFlag
import com.sk89q.worldguard.protection.flags.RegistryFlag
import com.sk89q.worldguard.protection.managers.storage.DriverType
import net.astrorbits.worldguard.i18n.LocaleTranslator
import java.util.Locale

/**
 * 一条补全候选。
 */
data class CompletionCandidate(val text: String, val tooltip: String)

/**
 * 一次补全的结果。
 *
 * @param start 当前 token 的起始偏移（Brigadier 用它决定替换范围）
 * @param end 当前 token 的结束偏移
 * @param awaiting 当前等待的参数种类（调试输出用）
 * @param candidates 候选列表
 */
data class CompletionResult(
    val start: Int,
    val end: Int,
    val awaiting: String,
    val candidates: List<CompletionCandidate>
)

/**
 * 纯函数式补全引擎：输入一行命令（不含前导斜杠）与光标位置，输出候选。
 *
 * 与 Brigadier 的耦合只在 [WGSuggestionProviders] 里，因此这里可以用 `/wgdebug suggest` 直接断言。
 */
object WGCompletionEngine {

    /**
     * 计算补全候选。
     *
     * @param root 根命令名（region / worldguard / god / ...）
     * @param head 从行首到光标处的命令文本（不含前导斜杠）
     * @param actor 命令来源
     * @param locale 语言
     * @param subcommandVisible 子命令别名是否对该来源可见；默认全部可见
     */
    fun suggest(
        root: String,
        head: String,
        actor: Actor,
        locale: String = LocaleTranslator.consoleLocale(),
        subcommandVisible: (String) -> Boolean = { true }
    ): CompletionResult {
        val scanned = scan(head)
        val current: Token
        val completed: List<Token>
        if (head.isEmpty()) {
            current = Token("", 0, 0)
            completed = emptyList()
        } else if (head.last().isWhitespace()) {
            current = Token("", head.length, head.length)
            completed = scanned
        } else {
            current = scanned.last()
            completed = scanned.dropLast(1)
        }

        val rootKey = root.lowercase()
        val nested = WGCompletionHints.NESTED[rootKey]
        val rest = if (completed.isEmpty()) emptyList() else completed.drop(1)

        val hint: CommandHint
        var subCommandTokenIndex = -1
        if (nested != null) {
            val subIndex = rest.indexOfFirst { !it.text.startsWith("-") }
            if (subIndex < 0) {
                if (current.text.startsWith("-")) {
                    return CompletionResult(current.start, current.end, "SUBCOMMAND", emptyList())
                }
                return CompletionResult(
                    current.start, current.end, "SUBCOMMAND",
                    subcommandCandidates(nested, current.text, locale, subcommandVisible)
                )
            }
            val matched = nested.firstOrNull { it.matches(rest[subIndex].text) }
                ?: return CompletionResult(current.start, current.end, "UNKNOWN_SUBCOMMAND", emptyList())
            hint = matched
            subCommandTokenIndex = subIndex
        } else {
            hint = WGCompletionHints.LEAF[rootKey]
                ?: return CompletionResult(current.start, current.end, "UNKNOWN_ROOT", emptyList())
        }

        var pendingValue: Char? = null
        val positionals = ArrayList<String>()
        for ((index, token) in rest.withIndex()) {
            if (index == subCommandTokenIndex) {
                continue
            }
            val text = token.text
            if (pendingValue != null) {
                pendingValue = null
                continue
            }
            if (isFlag(text)) {
                for (c in text.drop(1)) {
                    if (c in hint.valueFlags) {
                        pendingValue = c
                    }
                }
                continue
            }
            positionals.add(text)
        }

        val ctx = WGCompletionContext(actor)
        val kind: ArgKind = when {
            pendingValue != null -> valueFlagKind(hint, pendingValue)
            isFlag(current.text) -> ArgKind.FLAG
            else -> hint.positions.getOrNull(positionals.size)?.kind ?: ArgKind.NONE
        }
        val awaiting = if (pendingValue != null) "FLAG_VALUE(${pendingValue}):${kind.name}" else kind.name
        val candidates: List<CompletionCandidate> = when (kind) {
            ArgKind.NONE -> emptyList()
            ArgKind.REGION -> regionCandidates(ctx, includeGlobal = false, prefix = current.text, locale = locale)
            ArgKind.REGION_OR_GLOBAL -> regionCandidates(ctx, includeGlobal = true, prefix = current.text, locale = locale)
            ArgKind.WORLD -> prefixFilter(ctx.worldNames(), current.text).map {
                CompletionCandidate(it, LocaleTranslator.translate(locale, "worldguard.hint.world"))
            }
            ArgKind.PLAYER -> prefixFilter(ctx.playerNames(), current.text).map {
                CompletionCandidate(it, LocaleTranslator.translate(locale, "worldguard.hint.player"))
            }
            ArgKind.FLAG -> flagNameCandidates(hint, current.text, locale)
            ArgKind.FLAG_VALUE -> flagValueCandidates(ctx, positionals, locale)
            ArgKind.REGION_GROUP -> regionGroupCandidates(current.text, locale)
            ArgKind.PAGE -> pageCandidates(ctx, hint, current.text, locale)
            ArgKind.NUMBER -> numberCandidates(hint, pendingValue, current.text, locale)
            ArgKind.CONFIRM -> prefixFilter(listOf("confirm"), current.text).map {
                CompletionCandidate(it, LocaleTranslator.translate(locale, "worldguard.hint.confirm"))
            }
            ArgKind.DRIVER -> prefixFilter(
                DriverType.values().map { it.name.lowercase(Locale.ROOT) },
                current.text
            ).map {
                CompletionCandidate(it, LocaleTranslator.translate(locale, "worldguard.hint.driver"))
            }
            ArgKind.TOGGLE -> prefixFilter(listOf("on", "off"), current.text).map {
                CompletionCandidate(it, LocaleTranslator.translate(locale, "worldguard.hint.toggle"))
            }
        }

        return CompletionResult(current.start, current.end, awaiting, candidates)
    }

    /**
     * 调试用：把补全结果格式化成多行文本。
     */
    fun describe(result: CompletionResult): List<String> {
        val lines = ArrayList<String>()
        lines.add("CTX awaiting=${result.awaiting} start=${result.start} end=${result.end}")
        for (candidate in result.candidates) {
            lines.add("CAND ${result.start} ${result.end} ${candidate.text} ${candidate.tooltip}")
        }
        return lines
    }

    private fun subcommandCandidates(
        nested: List<CommandHint>,
        prefix: String,
        locale: String,
        subcommandVisible: (String) -> Boolean
    ): List<CompletionCandidate> {
        val seen = LinkedHashSet<String>()
        return nested.flatMap { it.aliases }
            .filter { it.startsWith(prefix, ignoreCase = true) }
            .filter { subcommandVisible(it) }
            .filter { seen.add(it) }
            .map { alias ->
                val hint = nested.first { alias in it.aliases }
                CompletionCandidate(alias, hint.desc)
            }
    }

    private fun regionCandidates(
        ctx: WGCompletionContext,
        includeGlobal: Boolean,
        prefix: String,
        locale: String
    ): List<CompletionCandidate> {
        val ids = ArrayList<String>()
        ctx.regions().take(MAX_REGION_CANDIDATES).forEach { region ->
            ids.add(region.id)
        }
        if (includeGlobal) {
            ids.add("__global__")
        }
        return ids.filter { it.startsWith(prefix, ignoreCase = true) || prefix.isEmpty() }
            .map { id ->
                val region = ctx.regions().firstOrNull { it.id == id }
                val tooltip = if (region == null) {
                    LocaleTranslator.translate(locale, "worldguard.hint.region")
                } else {
                    "owners: ${region.owners.size()} priority: ${region.priority} type: ${region.type.name.lowercase()}"
                }
                CompletionCandidate(quoteIfNeeded(id), tooltip)
            }
    }

    private fun flagNameCandidates(hint: CommandHint, prefix: String, locale: String): List<CompletionCandidate> {
        val names = ArrayList<String>()
        hint.flags.forEach { names.add("-$it") }
        hint.valueFlags.forEach { names.add("-$it") }
        if (names.isEmpty()) {
            return emptyList()
        }
        return names.filter { it.startsWith(prefix, ignoreCase = true) }
            .map { CompletionCandidate(it, LocaleTranslator.translate(locale, "worldguard.hint.flag")) }
    }

    private fun flagValueCandidates(
        ctx: WGCompletionContext,
        positionals: List<String>,
        locale: String
    ): List<CompletionCandidate> {
        val flagName = positionals.getOrNull(1) ?: return emptyList()
        val flag = ctx.findFlag(flagName) ?: return emptyList()
        return flagValueCandidates(flag, locale)
    }

    private fun flagValueCandidates(flag: Flag<*>, locale: String): List<CompletionCandidate> {
        return when (flag) {
            is StateFlag -> listOf("allow", "deny", "none").map { value ->
                CompletionCandidate(value, LocaleTranslator.translate(locale, "worldguard.flag.value.$value"))
            }
            is BooleanFlag -> listOf("true", "false").map { value ->
                CompletionCandidate(value, LocaleTranslator.translate(locale, "worldguard.flag.boolean.$value"))
            }
            is RegionGroupFlag -> listOf("members", "owners", "non_members", "non_owners", "all", "none").map { value ->
                CompletionCandidate(value, LocaleTranslator.translate(locale, "worldguard.region.group.$value"))
            }
            is EnumFlag<*> -> flag.enumClass.enumConstants.map { value ->
                CompletionCandidate(value.name.lowercase(), value.name.lowercase())
            }
            is SetFlag<*> -> flagValueCandidates(flag.type, locale)
            is RegistryFlag<*> -> flag.registry.keySet().map { it.toString() }
                .map { CompletionCandidate(it, flag.registry.javaClass.simpleName) }
            is NumberFlag -> flag.suggestedValues.map { CompletionCandidate(it.toString(), "number") }
            else -> emptyList()
        }
    }

    /**
     * 页码候选：按命令语义计算结果页数，而不是固定给一大段数字。
     *
     * <p>`list` 每页 10 条区域，`flags` 与 `flag -h` 每页 18 个 flag（上游开启等宽排版时的页大小）。</p>
     */
    private fun pageCandidates(
        ctx: WGCompletionContext,
        hint: CommandHint,
        prefix: String,
        locale: String
    ): List<CompletionCandidate> {
        val alias = hint.aliases.firstOrNull()?.lowercase()
        val total = when (alias) {
            "list" -> ceilDiv(ctx.regions().size, REGIONS_PER_PAGE)
            "flags", "flag" -> ceilDiv(ctx.flags().size, FLAGS_PER_PAGE)
            else -> MAX_PAGE_CANDIDATES
        }
        val pages = total.coerceIn(1, MAX_PAGE_CANDIDATES)
        return (1..pages).map { it.toString() }
            .filter { it.startsWith(prefix) }
            .map { CompletionCandidate(it, LocaleTranslator.translate(locale, "worldguard.hint.page")) }
    }

    /**
     * 数字候选：`setpriority` 给 0..10，`profile` 的分钟数给 1..10，`-i` 间隔给 1..100。
     */
    private fun numberCandidates(
        hint: CommandHint,
        pendingValue: Char?,
        prefix: String,
        locale: String
    ): List<CompletionCandidate> {
        val range = when {
            pendingValue == 'i' -> 1..100
            hint.aliases.firstOrNull()?.lowercase() == "profile" -> 1..10
            else -> 0..10
        }
        return range.map { it.toString() }
            .filter { it.startsWith(prefix) }
            .map { CompletionCandidate(it, LocaleTranslator.translate(locale, "worldguard.hint.number")) }
    }

    /**
     * 判定一个取值 flag 的值属于哪种候选类型。
     *
     * <p>按上游命令的实际语义硬编码：`-w` 是任意命令的世界参数，`-g` 是 flag 的适用人群，
     * `-h` 是 flag 帮助页，`-p` 在 `list` 是玩家所有者、在 `flags` 是页码（`profile -p` 是布尔开关），
     * `-i` 在 `profile` 是采样间隔，在 `list` 是 id 过滤子串。</p>
     */
    private fun valueFlagKind(hint: CommandHint, flag: Char): ArgKind {
        val alias = hint.aliases.firstOrNull()?.lowercase()
        return when (flag.lowercaseChar()) {
            'w' -> ArgKind.WORLD
            'g' -> ArgKind.REGION_GROUP
            'h' -> ArgKind.PAGE
            'p' -> when (alias) {
                "list" -> ArgKind.PLAYER
                "flags" -> ArgKind.PAGE
                else -> ArgKind.NONE
            }
            'i' -> if (alias == "profile") ArgKind.NUMBER else ArgKind.NONE
            else -> ArgKind.NONE
        }
    }

    /** flag 的适用人群候选。 */
    private fun regionGroupCandidates(prefix: String, locale: String): List<CompletionCandidate> =
        listOf("members", "owners", "non_members", "non_owners", "all", "none")
            .filter { it.startsWith(prefix, ignoreCase = true) }
            .map { CompletionCandidate(it, LocaleTranslator.translate(locale, "worldguard.region.group.$it")) }

    private fun ceilDiv(value: Int, divisor: Int): Int =
        if (value <= 0) 1 else (value + divisor - 1) / divisor

    private fun prefixFilter(values: List<String>, prefix: String): List<String> =
        values.filter { it.startsWith(prefix, ignoreCase = true) }

    private fun isFlag(text: String): Boolean =
        text.length > 1 && text.startsWith("-") && text != "--"

    private fun quoteIfNeeded(id: String): String =
        if (id.any { it.isWhitespace() }) "\"$id\"" else id

    private data class Token(val text: String, val start: Int, val end: Int)

    private fun scan(input: String): List<Token> {
        val tokens = ArrayList<Token>()
        val current = StringBuilder()
        var start = -1
        var quote: Char? = null
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                quote != null -> {
                    if (ch == quote) {
                        quote = null
                    } else {
                        current.append(ch)
                    }
                }
                ch == '\'' || ch == '"' -> {
                    quote = ch
                    if (start < 0) {
                        start = i
                    }
                }
                ch.isWhitespace() -> {
                    if (start >= 0) {
                        tokens.add(Token(current.toString(), start, i))
                        current.setLength(0)
                        start = -1
                    }
                }
                else -> {
                    if (start < 0) {
                        start = i
                    }
                    current.append(ch)
                }
            }
            i++
        }
        if (start >= 0) {
            tokens.add(Token(current.toString(), start, input.length))
        }
        return tokens
    }

    private const val MAX_REGION_CANDIDATES = 200
    private const val MAX_PAGE_CANDIDATES = 20
    private const val REGIONS_PER_PAGE = 10
    private const val FLAGS_PER_PAGE = 18
}
