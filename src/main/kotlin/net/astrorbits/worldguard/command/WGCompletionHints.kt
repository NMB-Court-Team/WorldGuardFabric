package net.astrorbits.worldguard.command

/**
 * 补全用的参数种类。
 */
enum class ArgKind {
    /** 不提供候选。 */
    NONE,

    /** 区域 id（当前世界）。 */
    REGION,

    /** 区域 id，允许 `__global__`。 */
    REGION_OR_GLOBAL,

    /** 世界名。 */
    WORLD,

    /** 在线玩家名。 */
    PLAYER,

    /** flag 名。 */
    FLAG,

    /** flag 值（类型由寄存器里的 flag 决定）。 */
    FLAG_VALUE,

    /** flag 的适用人群（members / owners / ...）。 */
    REGION_GROUP,

    /** 页码。 */
    PAGE,

    /** 优先级 / 普通整数。 */
    NUMBER,

    /** `confirm` 之类的固定词。 */
    CONFIRM,

    /** 存储驱动名（yaml/sql）。 */
    DRIVER,

    /** on/off。 */
    TOGGLE
}

/**
 * 一个位置参数的补全提示。
 */
data class PositionHint(val kind: ArgKind, val hintKey: String)

/**
 * 单条命令的补全元数据。
 *
 * <p>`flagSpec` 直接照抄 core 里 `@Command(flags = "...")` 的字符串：字符后面跟冒号的那一个才吃值，
 * 因此普通 flag 与取值 flag 的划分与上游解析器完全一致。</p>
 */
class CommandHint(
    val aliases: List<String>,
    val desc: String,
    flagSpec: String,
    val positions: List<PositionHint>
) {
    /** 全部 flag 字母。 */
    val flags: Set<Char> = parseFlags(flagSpec, wantValue = false)

    /** 会吃掉下一个参数的 flag 字母。 */
    val valueFlags: Set<Char> = parseFlags(flagSpec, wantValue = true)

    fun matches(token: String): Boolean = aliases.any { it.equals(token, ignoreCase = true) }

    fun startsWith(prefix: String): Boolean = aliases.any { it.startsWith(prefix, ignoreCase = true) }

    companion object {
        private fun parseFlags(spec: String, wantValue: Boolean): Set<Char> {
            val result = LinkedHashSet<Char>()
            var i = 0
            while (i < spec.length) {
                val c = spec[i]
                if (c == ':' || c == '?') {
                    i++
                    continue
                }
                val isValue = i + 1 < spec.length && spec[i + 1] == ':'
                if (isValue == wantValue) {
                    result.add(c)
                }
                i += if (isValue) 2 else 1
            }
            return result
        }
    }
}

/**
 * 45 条 legacy 命令的位置参数与 flag 语义表。
 *
 * 这张表是补全的唯一真源；命令本身的行为仍由 core 的 `@Command` 注解决定。两者不一致时以 core 为准并修正本表。
 */
object WGCompletionHints {

    /** 根命令 → 其子命令。 */
    val NESTED: Map<String, List<CommandHint>> = mapOf(
        "region" to regionCommands(),
        "regions" to regionCommands(),
        "rg" to regionCommands(),
        "worldguard" to worldGuardCommands(),
        "wg" to worldGuardCommands()
    )

    /** 单层根命令 → 自身参数表。 */
    val LEAF: Map<String, CommandHint> = buildMap {
        put("god", playerCommand("god", "Enable godmode on a player", "s"))
        put("ungod", playerCommand("ungod", "Disable godmode on a player", "s"))
        put("heal", playerCommand("heal", "Heal a player", "s"))
        put("slay", playerCommand("slay", "Slay a player", "s"))
        put("wglocate", playerCommand("wglocate", "Locate a player", ""))
        put("stack", CommandHint(listOf("stack"), "Stack items", "", emptyList()))
        put(";", CommandHint(listOf(";"), "Stack items", "", emptyList()))
        put(
            "stopfire",
            CommandHint(
                listOf("stopfire"), "Disables all fire spread temporarily", "",
                listOf(PositionHint(ArgKind.WORLD, "worldguard.hint.world"))
            )
        )
        put(
            "allowfire",
            CommandHint(
                listOf("allowfire"), "Allows all fire spread temporarily", "",
                listOf(PositionHint(ArgKind.WORLD, "worldguard.hint.world"))
            )
        )
        val haltActivity = CommandHint(
            listOf("halt-activity", "stoplag", "haltactivity"),
            "Attempts to cease as much activity in order to stop lag",
            "cis",
            listOf(PositionHint(ArgKind.CONFIRM, "worldguard.hint.confirm"))
        )
        put("halt-activity", haltActivity)
        put("stoplag", haltActivity)
        put("haltactivity", haltActivity)
        put("testbreak", debugCommand("testbreak", "Simulate a block break"))
        put("testplace", debugCommand("testplace", "Simulate a block place"))
        put("testinteract", debugCommand("testinteract", "Simulate a block interact"))
        put("testdamage", debugCommand("testdamage", "Simulate an entity damage"))
    }

    private fun regionCommands(): List<CommandHint> = listOf(
        CommandHint(
            listOf("define", "def", "d", "create"), "Defines a region", "ngw:",
            listOf(
                PositionHint(ArgKind.NONE, "worldguard.hint.region"),
                PositionHint(ArgKind.PLAYER, "worldguard.hint.player")
            )
        ),
        CommandHint(
            listOf("redefine", "update", "move"), "Re-defines the shape of a region", "gw:",
            listOf(PositionHint(ArgKind.REGION, "worldguard.hint.region"))
        ),
        CommandHint(
            listOf("claim"), "Claim a region", "",
            listOf(PositionHint(ArgKind.REGION, "worldguard.hint.region"))
        ),
        CommandHint(
            listOf("select", "sel", "s"), "Load a region as a WorldEdit selection", "w:",
            listOf(PositionHint(ArgKind.REGION, "worldguard.hint.region"))
        ),
        CommandHint(
            listOf("info", "i"), "Get information about a region", "usw:",
            listOf(PositionHint(ArgKind.REGION_OR_GLOBAL, "worldguard.hint.region"))
        ),
        CommandHint(
            listOf("list"), "Get a list of regions", "np:w:i:s",
            listOf(PositionHint(ArgKind.PAGE, "worldguard.hint.page"))
        ),
        CommandHint(
            listOf("flag", "f"), "Set flags", "g:w:eh:",
            listOf(
                PositionHint(ArgKind.REGION_OR_GLOBAL, "worldguard.hint.region"),
                PositionHint(ArgKind.FLAG, "worldguard.hint.flag"),
                PositionHint(ArgKind.FLAG_VALUE, "worldguard.hint.string")
            )
        ),
        CommandHint(
            listOf("flags"), "View region flags", "p:w:",
            listOf(
                PositionHint(ArgKind.PAGE, "worldguard.hint.page"),
                PositionHint(ArgKind.REGION_OR_GLOBAL, "worldguard.hint.region")
            )
        ),
        CommandHint(
            listOf("setpriority", "priority", "pri"), "Set the priority of a region", "w:",
            listOf(
                PositionHint(ArgKind.REGION, "worldguard.hint.region"),
                PositionHint(ArgKind.NUMBER, "worldguard.hint.priority")
            )
        ),
        CommandHint(
            listOf("setparent", "parent", "par"), "Set the parent of a region", "w:",
            listOf(
                PositionHint(ArgKind.REGION, "worldguard.hint.region"),
                PositionHint(ArgKind.REGION, "worldguard.hint.region")
            )
        ),
        CommandHint(
            listOf("remove", "delete", "del", "rem"), "Remove a region", "fuw:",
            listOf(PositionHint(ArgKind.REGION, "worldguard.hint.region"))
        ),
        CommandHint(
            listOf("load", "reload"), "Reload regions from file", "w:",
            listOf(PositionHint(ArgKind.WORLD, "worldguard.hint.world"))
        ),
        CommandHint(
            listOf("save", "write"), "Re-save regions to file", "w:",
            listOf(PositionHint(ArgKind.WORLD, "worldguard.hint.world"))
        ),
        CommandHint(
            listOf("migratedb"), "Migrate from one Protection Database to another.", "y",
            listOf(
                PositionHint(ArgKind.DRIVER, "worldguard.hint.driver"),
                PositionHint(ArgKind.DRIVER, "worldguard.hint.driver")
            )
        ),
        CommandHint(listOf("migrateuuid"), "Migrate loaded databases to use UUIDs", "", emptyList()),
        CommandHint(
            listOf("migrateheights"), "Migrate regions from old height limits to new height limits", "yw:",
            listOf(PositionHint(ArgKind.WORLD, "worldguard.hint.world"))
        ),
        CommandHint(
            listOf("teleport", "tp"), "Teleports you to the location associated with the region.", "csw:",
            listOf(PositionHint(ArgKind.REGION_OR_GLOBAL, "worldguard.hint.region"))
        ),
        CommandHint(
            listOf("toggle-bypass", "bypass"), "Toggle region bypassing, effectively ignoring bypass permissions.", "",
            listOf(PositionHint(ArgKind.TOGGLE, "worldguard.hint.toggle"))
        ),
        CommandHint(
            listOf("addmember", "addmem", "am"), "Add a member to a region", "nw:",
            listOf(
                PositionHint(ArgKind.REGION, "worldguard.hint.region"),
                PositionHint(ArgKind.PLAYER, "worldguard.hint.player")
            )
        ),
        CommandHint(
            listOf("addowner", "ao"), "Add an owner to a region", "nw:",
            listOf(
                PositionHint(ArgKind.REGION, "worldguard.hint.region"),
                PositionHint(ArgKind.PLAYER, "worldguard.hint.player")
            )
        ),
        CommandHint(
            listOf("removemember", "remmember", "removemem", "remmem", "rm"), "Remove a member from a region", "naw:",
            listOf(
                PositionHint(ArgKind.REGION, "worldguard.hint.region"),
                PositionHint(ArgKind.PLAYER, "worldguard.hint.player")
            )
        ),
        CommandHint(
            listOf("removeowner", "remowner", "ro"), "Remove an owner from a region", "naw:",
            listOf(
                PositionHint(ArgKind.REGION, "worldguard.hint.region"),
                PositionHint(ArgKind.PLAYER, "worldguard.hint.player")
            )
        )
    )

    private fun worldGuardCommands(): List<CommandHint> = listOf(
        CommandHint(listOf("version"), "Get the WorldGuard version", "", emptyList()),
        CommandHint(listOf("reload"), "Reload WorldGuard configuration", "", emptyList()),
        CommandHint(listOf("report"), "Writes a report on WorldGuard", "p", emptyList()),
        CommandHint(
            listOf("profile"), "Profile the CPU usage of the server", "t:i:p",
            listOf(PositionHint(ArgKind.NUMBER, "worldguard.hint.minutes"))
        ),
        CommandHint(listOf("stopprofile"), "Stop a running profile", "", emptyList()),
        CommandHint(
            listOf("flushstates", "clearstates"), "Flush the state manager", "",
            listOf(PositionHint(ArgKind.PLAYER, "worldguard.hint.player"))
        ),
        CommandHint(listOf("running", "queue"), "List running tasks", "", emptyList()),
        CommandHint(listOf("debug"), "Debugging commands", "", emptyList())
    )

    private fun playerCommand(alias: String, desc: String, flagSpec: String): CommandHint =
        CommandHint(
            listOf(alias), desc, flagSpec,
            listOf(PositionHint(ArgKind.PLAYER, "worldguard.hint.player"))
        )

    private fun debugCommand(alias: String, desc: String): CommandHint =
        CommandHint(
            listOf(alias), desc, "ts",
            listOf(PositionHint(ArgKind.PLAYER, "worldguard.hint.player"))
        )
}
