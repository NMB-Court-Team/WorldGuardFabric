package net.astrorbits.worldguard.command

/**
 * 与 legacy `CommandContext` 规则一致的切词器。
 *
 * 规则（与上游 `CommandContext` 的解析保持一致）：
 * - 空白分隔；
 * - 单引号与双引号可以包裹含空格的整段，引号本身不进入 token；
 * - 连续空白不产生空 token；末尾未闭合的引号仍然产出当前 token。
 *
 * flag（`-f`、`-f value`、`--`）不在这里处理：命令执行时把 token 原样交给 `CommandContext`，
 * 补全引擎才会按 hint 判断哪些 flag 吃值。
 */
object WGTokens {

    /**
     * 把一行原始参数切成 token 列表。
     */
    fun tokenize(input: String): List<String> {
        val tokens = ArrayList<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var started = false

        for (ch in input) {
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
                    started = true
                }
                ch.isWhitespace() -> {
                    if (started) {
                        tokens.add(current.toString())
                        current.setLength(0)
                        started = false
                    }
                }
                else -> {
                    current.append(ch)
                    started = true
                }
            }
        }

        if (started) {
            tokens.add(current.toString())
        }
        return tokens
    }
}
