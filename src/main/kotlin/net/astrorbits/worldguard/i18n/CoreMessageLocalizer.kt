package net.astrorbits.worldguard.i18n

import com.sk89q.worldedit.util.formatting.text.TextComponent
import com.sk89q.worldedit.util.formatting.text.Component

/**
 * core 硬编码英文消息的本地化层。
 *
 * <p>core 的命令实现直接拼接英文句子（`sender.print("Region flag … set on …")`）或用英文抛出
 * [com.sk89q.minecraft.util.commands.CommandException]，这些文本不会经过语言文件。本层维护一张
 * `(正则, 键)` 表，在玩家出口处把命中的整条消息替换为当前语言下的文案。</p>
 *
 * <p>约束：</p>
 * <ul>
 *     <li>只处理玩家可见的纯文本出口（[com.sk89q.worldguard.fabric.FabricPlayer] 的
 *     `print(String)`、`printError(String)` 与单文本组件 `print(Component)`）；控制台与日志不翻。</li>
 *     <li>整条消息必须完整命中某条规则才替换；未命中时原样输出，因此 core 的复合组件
 *     （带颜色分片、`hover`、`click` 的 `/rg info`、`/rg flags` 输出）保持原样。</li>
 *     <li>语言归一化为 [LocaleTranslator.DEFAULT_LOCALE] 时直接跳过，英文原文即目标文案。</li>
 *     <li>系统属性 `-Dworldguardfabric.localizeCoreMessages=false` 可整体关闭本层。</li>
 * </ul>
 */
object CoreMessageLocalizer {
    /** 关闭本层本地化的系统属性名；未设置时默认启用。 */
    private const val ENABLED_PROPERTY: String = "worldguardfabric.localizeCoreMessages"

    /**
     * 一条转换规则。
     *
     * @property pattern 完整匹配整条消息的正则，捕获组依次作为语言文案的 `%s` 参数
     * @property key 语言文件中的键
     */
    private class Rule(val pattern: Regex, val key: String)

    /**
     * 规则表，按加入顺序匹配；每条规则都要求与整条消息完全匹配。
     *
     * 正则中的捕获组顺序必须与对应语言文案里 `%s` 的出现顺序一致。
     */
    private val rules: List<Rule> = listOf(
        // 区域创建与删除
        Rule(Regex("""A new region has been made named '(.+)'\."""), "worldguard.core.region.created"),
        Rule(Regex("""A new region has been claimed named '(.+)'\."""), "worldguard.core.region.claimed"),
        Rule(Regex("""Successfully removed (.+)\."""), "worldguard.core.region.removed"),
        Rule(Regex("""No region could be found with the name of '(.+)'\."""), "worldguard.core.region.not_found"),
        Rule(
            Regex("""A region with that name already exists\. Please choose another name\. To change the shape, use /region redefine (.+)\."""),
            "worldguard.core.region.exists_redefine"
        ),
        Rule(
            Regex("""A region with that name already exists\. Please choose another name\."""),
            "worldguard.core.region.exists"
        ),
        Rule(Regex("""Region selected as (.+)"""), "worldguard.core.region.selected"),

        // 标志与优先级
        Rule(Regex("""Region flag (.+) set on '(.+)' to '(.+)'\."""), "worldguard.core.flag.set"),
        Rule(
            Regex("""Region flag (.+) removed from '(.+)'\. \(Any -g\(roups\) were also removed\.\)"""),
            "worldguard.core.flag.unset"
        ),
        Rule(Regex("""Region group flag for '(.+)' reset to default\."""), "worldguard.core.flag.group.reset"),
        Rule(Regex("""Region group flag for '(.+)' set\."""), "worldguard.core.flag.group.set"),
        Rule(Regex("""Region flag '(.+)' does not have a group flag!"""), "worldguard.core.flag.no_group"),
        Rule(
            Regex("""Priority of '(.+)' set to (-?\d+) \(higher numbers override\)\."""),
            "worldguard.core.priority.set"
        ),

        // 圈地（/rg claim）
        Rule(Regex("""This region overlaps with someone else's region\."""), "worldguard.core.claim.overlap"),
        Rule(
            Regex("""You may only claim regions inside existing regions that you or your group own\."""),
            "worldguard.core.claim.inside_only"
        ),
        Rule(
            Regex("""Polygons are currently not supported for /rg claim\."""),
            "worldguard.core.claim.no_polygon"
        ),
        Rule(Regex("""This region is too large to claim\."""), "worldguard.core.claim.too_large"),
        Rule(Regex("""Max\. volume: (\d+), your volume: (\d+)"""), "worldguard.core.claim.volume"),

        // 通用错误提示
        Rule(Regex("""You don't have permission to do that\."""), "worldguard.core.error.permission"),
        Rule(
            Regex("""You do not have permission to use this command\."""),
            "worldguard.core.error.no_permission"
        ),
        Rule(Regex("""Please specify the world with -(\S+) world_name\."""), "worldguard.core.error.specify_world"),
        Rule(
            Regex("""You're standing in several regions \(please pick one\)\."""),
            "worldguard.core.error.several_regions"
        ),
        Rule(
            Regex(
                """Region support is disabled in the target world\. It can be enabled per-world in WorldGuard's configuration files\. However, you may need to restart your server afterwards\."""
            ),
            "worldguard.core.error.regions_disabled"
        ),
        Rule(
            Regex(
                """Region data failed to load for this world\. Please ask a server administrator to read the logs to identify the reason\."""
            ),
            "worldguard.core.error.region_data_failed"
        ),
        Rule(
            Regex("""Sorry, you can only use cuboids and polygons for WorldGuard regions\."""),
            "worldguard.core.error.only_cuboids"
        ),
        Rule(Regex("""No region manager exists for world '(.+)'\."""), "worldguard.core.error.no_manager"),
        Rule(
            Regex("""You already own the maximum allowed amount of regions\."""),
            "worldguard.core.error.max_owned"
        ),
        Rule(
            Regex("""List some names to remove, or use -a to remove all\."""),
            "worldguard.core.error.list_names"
        ),
        Rule(
            Regex(
                """Please select an area first\. Use WorldEdit to make a selection! \(see: https://worldedit\.enginehub\.org/en/latest/usage/regions/selections/\)\."""
            ),
            "worldguard.core.error.select_area"
        ),
        Rule(Regex("""Please specify a region name\."""), "worldguard.core.error.specify_region_name"),
        Rule(Regex("""The region has no center point\."""), "worldguard.core.error.region_no_center"),
        Rule(
            Regex("""The region has no teleport point associated\."""),
            "worldguard.core.error.region_no_teleport"
        ),
        Rule(
            Regex("""Center teleport is only available in Spectator gamemode\."""),
            "worldguard.core.error.teleport_spectator"
        ),
        Rule(Regex("""Target region not found!"""), "worldguard.core.error.target_not_found"),
        Rule(Regex("""Invalid usage\."""), "worldguard.core.error.invalid_usage"),
        Rule(Regex("""Command failed\."""), "worldguard.core.error.command_failed"),
        Rule(
            Regex("""An internal error occurred while executing the command; see the server log\."""),
            "worldguard.core.error.internal"
        ),
        Rule(Regex("""Task was cancelled\."""), "worldguard.core.error.task_cancelled"),
        Rule(Regex("""Task was interrupted\."""), "worldguard.core.error.task_interrupted"),

        // /god、/heal、/slay、/stack、/compass 等通用命令
        Rule(Regex("""God mode enabled! Use /ungod to disable\."""), "worldguard.core.god.enabled"),
        Rule(Regex("""God mode disabled!"""), "worldguard.core.god.disabled"),
        Rule(Regex("""God enabled by (.+)\."""), "worldguard.core.god.enabled_by"),
        Rule(Regex("""God disabled by (.+)\."""), "worldguard.core.god.disabled_by"),
        Rule(Regex("""Players now have god mode\."""), "worldguard.core.god.enabled_all"),
        Rule(Regex("""Players no longer have god mode\."""), "worldguard.core.god.disabled_all"),
        Rule(Regex("""Healed!"""), "worldguard.core.heal.self"),
        Rule(Regex("""Healed by (.+)\."""), "worldguard.core.heal.by"),
        Rule(Regex("""Players healed\."""), "worldguard.core.heal.all"),
        Rule(Regex("""Slain!"""), "worldguard.core.slay.self"),
        Rule(Regex("""Slain by (.+)\."""), "worldguard.core.slay.by"),
        Rule(Regex("""Players slain\."""), "worldguard.core.slay.all"),
        Rule(Regex("""Compass reset to spawn\."""), "worldguard.core.compass.reset"),
        Rule(Regex("""Compass repointed\."""), "worldguard.core.compass.repoint"),
        Rule(Regex("""Items compacted into stacks!"""), "worldguard.core.stack.compacted"),

        // /rg 全局开关与绕过
        Rule(
            Regex("""Fire spread was already globally disabled\."""),
            "worldguard.core.fire.disabled_already"
        ),
        Rule(Regex("""Fire spread was already globally enabled\."""), "worldguard.core.fire.enabled_already"),
        Rule(
            Regex("""ALL intensive server activity is not allowed\."""),
            "worldguard.core.busy.deny"
        ),
        Rule(Regex("""ALL intensive server activity is allowed\."""), "worldguard.core.busy.allow"),
        Rule(Regex("""ALL intensive server activity halted\."""), "worldguard.core.busy.halt"),
        Rule(
            Regex("""ALL intensive server activity is now allowed\."""),
            "worldguard.core.busy.now_allowed"
        ),
        Rule(
            Regex("""You are now bypassing region protection \(as long as you have permission\)\."""),
            "worldguard.core.bypass.enabled"
        ),
        Rule(
            Regex("""You are no longer bypassing region protection\."""),
            "worldguard.core.bypass.disabled"
        ),

        // 选区魔杖与状态类输出
        Rule(Regex("""Applicable regions: (.+)"""), "worldguard.core.wand.regions"),
        Rule(Regex("""WorldGuard: No defined regions here!"""), "worldguard.core.wand.none"),
        Rule(
            Regex("""WorldGuard configuration reloaded\."""),
            "worldguard.core.reload.done"
        ),
        Rule(Regex("""Cleared all states\."""), "worldguard.core.states.cleared"),
        Rule(Regex("""Cleared states for player "(.+)"\."""), "worldguard.core.states.cleared_player"),
        Rule(Regex("""There are currently no running tasks\."""), "worldguard.core.tasks.none"),
    )

    /**
     * 本层是否启用，由系统属性 [ENABLED_PROPERTY] 控制。
     *
     * @return `false` 表示关闭本地化，所有出口原样输出英文
     */
    fun enabled(): Boolean = System.getProperty(ENABLED_PROPERTY, "true").toBoolean()

    /**
     * 把一条纯文本消息翻译成目标语言。
     *
     * @param locale 目标语言标签，允许为 `null`；内部按 [LocaleTranslator.normalize] 归一化
     * @param message 待翻译的完整消息
     * @return 翻译后的文案；消息为空、语言为英文、本层关闭或未命中任何规则时返回 `null`
     */
    @JvmStatic
    fun localize(locale: String?, message: String?): String? {
        if (message.isNullOrEmpty() || !enabled()) {
            return null
        }
        val normalized = LocaleTranslator.normalize(locale)
        if (normalized == LocaleTranslator.DEFAULT_LOCALE) {
            return null
        }
        for (rule in rules) {
            val match = rule.pattern.matchEntire(message) ?: continue
            val args = match.groupValues.drop(1).toTypedArray()
            return LocaleTranslator.translate(normalized, rule.key, *args)
        }
        return null
    }

    /**
     * 把单文本组件的消息翻译成目标语言。
     *
     * <p>只有"无子组件、无 `click`、无 `hover`"的文本组件参与替换，原始样式（颜色、装饰）保留在替换结果上。
     * 带子组件或交互事件的组件由 core 自行拼装，替换会破坏原有交互，因此原样返回。</p>
     *
     * @param locale 目标语言标签，允许为 `null`
     * @param component 待翻译的组件，允许为 `null`
     * @return 替换后的组件；不应替换或无法替换时返回 `null`
     */
    @JvmStatic
    fun localizeComponent(locale: String?, component: Component?): Component? {
        if (component !is TextComponent) {
            return null
        }
        if (component.children().isNotEmpty()) {
            return null
        }
        val style = component.style()
        if (style.clickEvent() != null || style.hoverEvent() != null) {
            return null
        }
        val localized = localize(locale, component.content()) ?: return null
        return TextComponent.of(localized, style)
    }
}
