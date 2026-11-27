package net.astrorbits.worldguard.i18n

import com.sk89q.worldedit.util.formatting.text.Component
import com.sk89q.worldedit.util.formatting.text.TextComponent
import com.sk89q.worldedit.util.formatting.text.format.TextColor
import com.sk89q.worldedit.util.formatting.text.format.TextDecoration
import com.sk89q.worldedit.util.formatting.text.serializer.legacy.LegacyComponentSerializer
import com.sk89q.worldedit.util.formatting.text.serializer.plain.PlainComponentSerializer

/**
 * 游戏过程中固定英文提示的本地化。
 *
 * <p>只替换内置默认句。区域标志、世界配置或黑名单里写明的自定义句子不匹配这些整句，原样发给玩家。
 * 语言不是 [LocaleTranslator] 归一化后的 {@code zh_cn}，或 [CoreMessageLocalizer.enabled] 为假时，
 * 替换方法返回 {@code null}，调用方继续发送原文。三个区域列表文案方法在这两种情况下也返回原来的英文。</p>
 *
 * <p>带红字前缀的拒绝句在中文里用红色加粗的「注意：」接灰色正文。建筑权限的默认句保持整句黄色，没有这个前缀。
 * 带点击或悬停的组件不替换，避免拆掉区域列表上的命令。</p>
 */
object GameplayMessageLocalizer {
    private val colorCode = Regex("[§&][0-9A-FK-ORa-fk-or]")

    private val denyWhatKeys = mapOf(
        "place fire" to "worldguard.message.deny.what.place_fire",
        "place that block" to "worldguard.message.deny.what.place_block",
        "break that block" to "worldguard.message.deny.what.break_block",
        "use dynamite" to "worldguard.message.deny.what.dynamite",
        "use that" to "worldguard.message.deny.what.use",
        "open that" to "worldguard.message.deny.what.open",
        "sleep" to "worldguard.message.deny.what.sleep",
        "use anchors" to "worldguard.message.deny.what.anchors",
        "use explosives" to "worldguard.message.deny.what.explosives",
        "place things" to "worldguard.message.deny.what.place_things",
        "change that" to "worldguard.message.deny.what.change",
        "PvP" to "worldguard.message.deny.what.pvp",
        "hit that" to "worldguard.message.deny.what.hit",
        "damage that" to "worldguard.message.deny.what.damage",
        "harm that" to "worldguard.message.deny.what.harm",
        "spawn that" to "worldguard.message.deny.what.spawn",
        "break paintings" to "worldguard.message.deny.what.paintings",
        "break item frames" to "worldguard.message.deny.what.item_frames",
        "break armor stands" to "worldguard.message.deny.what.armor_stands",
        "break vehicles" to "worldguard.message.deny.what.vehicles",
        "break things" to "worldguard.message.deny.what.break_things",
        "chat" to "worldguard.message.deny.what.chat",
        "use that command" to "worldguard.message.deny.what.command",
    )

    /**
     * 黑名单事件的内置动词。
     *
     * 长短语在前，一条短语是另一条的前缀时先认长短语。
     * 后两项分别是告知/踢出句和封禁句的语言键。
     */
    private val blacklistVerbs = listOf(
        Triple("interact with", "worldguard.message.blacklist.action.interact_with", "worldguard.message.blacklist.ban.interact_with"),
        Triple("destroy with", "worldguard.message.blacklist.action.destroy_with", "worldguard.message.blacklist.ban.destroy_with"),
        Triple("acquire", "worldguard.message.blacklist.action.acquire", "worldguard.message.blacklist.ban.acquire"),
        Triple("dispense", "worldguard.message.blacklist.action.dispense", "worldguard.message.blacklist.ban.dispense"),
        Triple("break", "worldguard.message.blacklist.action.break", "worldguard.message.blacklist.ban.break"),
        Triple("equip", "worldguard.message.blacklist.action.equip", "worldguard.message.blacklist.ban.equip"),
        Triple("place", "worldguard.message.blacklist.action.place", "worldguard.message.blacklist.ban.place"),
        Triple("use", "worldguard.message.blacklist.action.use", "worldguard.message.blacklist.ban.use"),
        Triple("drop", "worldguard.message.blacklist.action.drop", "worldguard.message.blacklist.ban.drop"),
    )

    private val denyAction = Regex("""Hey! Sorry, but you can't (.+) here\.""")
    private val dataFailed = "Region data for WorldGuard failed to load for this world, so everything has been protected as a precaution. Please inform a server administrator."
    private val bypassOn = "You are bypassing region protection. You can toggle this with /rg bypass"
    private val bypassOff = "You are not bypassing region protection. You can toggle this with /rg bypass"
    private val notifyEnter = Regex("""WG: ([A-Za-z0-9_]{1,16}) entered NOTIFY region: (.*)""")
    private val notifyLeave = Regex("""WG: ([A-Za-z0-9_]{1,16}) left NOTIFY region""")
    private val fireDisabled = Regex("""Fire spread has been globally disabled for '(.+)' by (.+)\.""")
    private val fireEnabled = Regex("""Fire spread has been globally for '(.+)' re-enabled by (.+)\.""")
    private val haltedBy = Regex("""ALL intensive server activity halted by (.+)\.""")
    private val allowedNow = "ALL intensive server activity is now allowed."
    private val haltedBySilent = Regex("""\(Silent\) ALL intensive server activity halted by (.+)\.""")
    private val allowedSilent = "(Silent) ALL intensive server activity is now allowed."
    private val entitiesRemoved = Regex("""(\d+) entities \(>10\) auto-removed from (.+)""")
    private val protectedRegion = Regex("""\(This region is NOW PROTECTED from modification from others\. Don't want that\? Use /rg flag (.+) passthrough allow\)""")
    private val spawnOverlap = "Warning! This region overlaps vanilla's spawn protection. WorldGuard cannot override this, and only server operators will be able to interact with this area."
    private val saveFailing = Regex("""\(Warning: The background saving of region data is failing for these worlds: (.+)\. Your changes are getting lost\. See the server log for more information\.\)""")

    /**
     * 在发送前把一条纯文本默认句换成中文。
     *
     * <p>只命中四句：静默停止高负载活动、静默恢复高负载活动、自动移除超过 10 个实体，
     * 以及区域数据加载失败。带颜色的拒绝句由 [localizeRawComponent] 处理。</p>
     *
     * @param locale 玩家语言标签，允许为 {@code null}
     * @param message 尚未发送的原文，可以带颜色码
     * @return 中文句子；不是上述四句，或当前不该翻译时返回 {@code null}
     */
    @JvmStatic
    fun localizePlain(locale: String?, message: String?): String? {
        if (message.isNullOrEmpty() || !chinese(locale)) {
            return null
        }
        val text = readable(message)
        haltedBySilent.matchEntire(text)?.let { match ->
            return fill(locale, "worldguard.message.busy.halted_by_silent", "name" to match.groupValues[1])
        }
        if (text == allowedSilent) {
            return LocaleTranslator.translate(locale, "worldguard.message.busy.allowed_silent")
        }
        entitiesRemoved.matchEntire(text)?.let { match ->
            return fill(
                locale,
                "worldguard.message.busy.removed",
                "world" to match.groupValues[2],
                "count" to match.groupValues[1],
            )
        }
        if (text == dataFailed) {
            return LocaleTranslator.translate(locale, "worldguard.message.deny.data_failed")
        }
        return null
    }

    /**
     * 把带颜色码的拒绝默认句换成带颜色的中文组件。
     *
     * @param locale 玩家语言标签，允许为 {@code null}
     * @param message {@code printRaw} 收到的原文
     * @return 中文组件；不是这几条默认拒绝句时返回 {@code null}
     */
    @JvmStatic
    fun localizeRawComponent(locale: String?, message: String?): Component? {
        if (message.isNullOrEmpty() || !chinese(locale)) {
            return null
        }
        return denyComponent(locale, readable(message))
    }

    /**
     * 把一条组件形式的固定提示换成中文组件。
     *
     * <p>组件自身或任一子组件带有点击或悬停时返回 {@code null}。</p>
     *
     * @param locale 玩家语言标签，允许为 {@code null}
     * @param component 待发送的组件，允许为 {@code null}
     * @return 中文组件；不该替换时返回 {@code null}
     */
    @JvmStatic
    fun localizeComponent(locale: String?, component: Component?): Component? {
        if (component == null || !chinese(locale) || interactive(component)) {
            return null
        }
        val text = PlainComponentSerializer.INSTANCE.serialize(component).trim()
        if (component is TextComponent && component.children().isEmpty()) {
            val simple = simpleLine(locale, text)
            if (simple != null) {
                return TextComponent.of(simple).style(component.style())
            }
        }
        return composite(locale, text)
    }

    /**
     * 黑名单默认踢出或封禁句。
     *
     * <p>只识别以 {@code You can't } 或 {@code Banned: You can't } 开头、并且动词是黑名单内置描述的句子。
     * 自定义 {@code message} 不走这里。</p>
     *
     * @param locale 玩家语言标签，允许为 {@code null}
     * @param message 踢出或封禁原因
     * @return 中文原因；不是默认句时返回 {@code null}
     */
    @JvmStatic
    fun localizeDiscipline(locale: String?, message: String?): String? {
        if (message.isNullOrEmpty() || !chinese(locale)) {
            return null
        }
        splitDiscipline("Banned: You can't ", message, ban = true)?.let { (key, item) ->
            return fillItem(locale, key, item)
        }
        splitDiscipline("You can't ", message, ban = false)?.let { (key, item) ->
            return fillItem(locale, key, item)
        }
        return null
    }

    /**
     * 黑名单默认告知句，物品名保留为原来的组件。
     *
     * @param locale 玩家语言标签，允许为 {@code null}
     * @param description 黑名单事件的英文动词短语
     * @param item 物品或方块的显示组件
     * @return 中文句子；动词不是内置描述时返回 {@code null}
     */
    @JvmStatic
    fun blacklistTell(locale: String?, description: String?, item: Component): Component? {
        if (description.isNullOrEmpty() || !chinese(locale)) {
            return null
        }
        val verb = blacklistVerbs.firstOrNull { it.first == description } ?: return null
        return splitItemTemplate(locale, verb.second, item)
    }

    /**
     * 多区域选择列表的标题。
     *
     * @param locale 玩家语言标签，允许为 {@code null}
     * @return 中文为「当前位置的区域：」，其他语言为 {@code Current regions: }
     */
    @JvmStatic
    fun currentRegionsLabel(locale: String?): String {
        if (!chinese(locale)) {
            return "Current regions: "
        }
        return LocaleTranslator.translate(locale, "worldguard.message.regions.current")
    }

    /**
     * 多区域选择列表里，区域名悬停的说明。
     *
     * @param locale 玩家语言标签，允许为 {@code null}
     * @return 中文为「点击选择该区域」，其他语言为 {@code Click to pick this region}
     */
    @JvmStatic
    fun pickRegionLabel(locale: String?): String {
        if (!chinese(locale)) {
            return "Click to pick this region"
        }
        return LocaleTranslator.translate(locale, "worldguard.message.regions.pick")
    }

    /**
     * 多区域选择列表末尾的隐藏区域数量。
     *
     * @param locale 玩家语言标签，允许为 {@code null}
     * @param count 因权限被藏起的区域数，非负
     * @param leading 前面已经列出可见区域时为 {@code true}。此时短语接在这些区域 id 后面，中文用顿号接「以及」。
     * 为 {@code false} 时列表里没有可见区域，短语直接接在标题后面
     * @return 隐藏区域数量短语
     */
    @JvmStatic
    fun hiddenRegionsLabel(locale: String?, count: Int, leading: Boolean): String {
        val key = if (leading) "worldguard.message.regions.hidden_and" else "worldguard.message.regions.hidden_only"
        if (!chinese(locale)) {
            return if (leading) ", and $count hidden regions" else "$count hidden regions"
        }
        return LocaleTranslator.translate(locale, key, count)
    }

    private fun chinese(locale: String?): Boolean =
        CoreMessageLocalizer.enabled() && LocaleTranslator.normalize(locale) == "zh_cn"

    private fun denyComponent(locale: String?, text: String): Component? {
        denyAction.matchEntire(text)?.let { match ->
            val action = denyWhatKeys[match.groupValues[1]]?.let { LocaleTranslator.translate(locale, it) }
                ?: match.groupValues[1]
            return attention(locale, LocaleTranslator.translate(locale, "worldguard.message.deny.body", action))
        }
        if (text == "Hey! You are not permitted to enter this area.") {
            return attention(locale, LocaleTranslator.translate(locale, "worldguard.message.deny.enter"))
        }
        if (text == "Hey! You are not permitted to leave this area.") {
            return attention(locale, LocaleTranslator.translate(locale, "worldguard.message.deny.exit"))
        }
        if (text == "Sorry, but you are not permitted to do that here.") {
            return TextComponent.of(LocaleTranslator.translate(locale, "worldguard.message.deny.build"), TextColor.YELLOW)
        }
        return null
    }

    private fun attention(locale: String?, body: String): TextComponent {
        val prefix = LocaleTranslator.translate(locale, "worldguard.message.deny.prefix")
        return TextComponent.of(prefix, TextColor.RED, setOf(TextDecoration.BOLD))
            .append(TextComponent.of(body, TextColor.GRAY))
    }

    private fun simpleLine(locale: String?, text: String): String? {
        if (text == bypassOn) {
            return LocaleTranslator.translate(locale, "worldguard.message.bypass.on")
        }
        if (text == bypassOff) {
            return LocaleTranslator.translate(locale, "worldguard.message.bypass.off")
        }
        return null
    }

    private fun composite(locale: String?, text: String): Component? {
        notifyEnter.matchEntire(text)?.let { match ->
            return notify(locale, match.groupValues[1], "worldguard.message.notify.enter", match.groupValues[2])
        }
        notifyLeave.matchEntire(text)?.let { match ->
            return notify(locale, match.groupValues[1], "worldguard.message.notify.leave", null)
        }
        fireDisabled.matchEntire(text)?.let { match ->
            return yellow(fill(locale, "worldguard.message.fire.disabled", "world" to match.groupValues[1], "name" to match.groupValues[2]))
        }
        fireEnabled.matchEntire(text)?.let { match ->
            return yellow(fill(locale, "worldguard.message.fire.enabled", "world" to match.groupValues[1], "name" to match.groupValues[2]))
        }
        haltedBy.matchEntire(text)?.let { match ->
            return yellow(fill(locale, "worldguard.message.busy.halted_by", "name" to match.groupValues[1]))
        }
        if (text == allowedNow) {
            return yellow(LocaleTranslator.translate(locale, "worldguard.core.busy.now_allowed"))
        }
        protectedRegion.matchEntire(text)?.let { match ->
            val command = "/rg flag ${match.groupValues[1]} passthrough allow"
            return TextComponent.of(LocaleTranslator.translate(locale, "worldguard.message.region.protected_before"), TextColor.GRAY)
                .append(TextComponent.of(command, TextColor.AQUA))
                .append(TextComponent.of(LocaleTranslator.translate(locale, "worldguard.message.region.protected_after"), TextColor.GRAY))
        }
        if (text == spawnOverlap) {
            return TextComponent.of(LocaleTranslator.translate(locale, "worldguard.message.region.spawn_prefix"), TextColor.RED)
                .append(TextComponent.of(LocaleTranslator.translate(locale, "worldguard.message.region.spawn_body"), TextColor.WHITE))
        }
        saveFailing.matchEntire(text)?.let { match ->
            return TextComponent.of(
                fill(locale, "worldguard.message.region.save_failing", "worlds" to match.groupValues[1]),
                TextColor.GOLD,
            )
        }
        return null
    }

    private fun notify(locale: String?, name: String, detailKey: String, regions: String?): TextComponent {
        val detail = if (regions == null) {
            LocaleTranslator.translate(locale, detailKey)
        } else {
            fill(locale, detailKey, "regions" to regions)
        }
        return TextComponent.of(LocaleTranslator.translate(locale, "worldguard.message.notify.prefix"), TextColor.GRAY)
            .append(TextComponent.of(name, TextColor.LIGHT_PURPLE))
            .append(TextComponent.of(detail, TextColor.GOLD))
    }

    private fun yellow(text: String): TextComponent = TextComponent.of(text, TextColor.YELLOW)

    private fun splitDiscipline(prefix: String, message: String, ban: Boolean): Pair<String, String>? {
        if (!message.startsWith(prefix)) {
            return null
        }
        val rest = message.substring(prefix.length)
        for ((verb, actionKey, banKey) in blacklistVerbs) {
            val item = when {
                rest == verb -> ""
                rest.startsWith("$verb ") -> rest.substring(verb.length + 1)
                else -> continue
            }
            return (if (ban) banKey else actionKey) to item
        }
        return null
    }

    private fun fillItem(locale: String?, key: String, item: String): String =
        LocaleTranslator.translate(locale, key).replace("{item}", item)

    private fun splitItemTemplate(locale: String?, key: String, item: Component): TextComponent {
        val parts = LocaleTranslator.translate(locale, key).split("{item}", limit = 2)
        val head = TextComponent.of(parts[0])
        if (parts.size == 1) {
            return head.append(item)
        }
        return head.append(item).append(TextComponent.of(parts[1]))
    }

    private fun fill(locale: String?, key: String, vararg tokens: Pair<String, String>): String {
        var text = LocaleTranslator.translate(locale, key)
        for ((name, value) in tokens) {
            text = text.replace("{$name}", value)
        }
        return text
    }

    private fun readable(message: String): String {
        val options = ArrayList<String>()
        options.add(strip(message))
        legacyPlain(message, null)?.let { options.add(it) }
        legacyPlain(message, '&')?.let { options.add(it) }
        legacyPlain(message, LegacyComponentSerializer.CHARACTER)?.let { options.add(it) }
        return options.firstOrNull {
            it.startsWith("Hey!") || it.startsWith("Sorry,") || it.startsWith("Region data for WorldGuard")
        } ?: strip(message)
    }

    private fun legacyPlain(message: String, character: Char?): String? {
        return try {
            val component = if (character == null) {
                LegacyComponentSerializer.INSTANCE.deserialize(message)
            } else {
                LegacyComponentSerializer.INSTANCE.deserialize(message, character)
            }
            strip(PlainComponentSerializer.INSTANCE.serialize(component))
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun strip(text: String): String = text.replace(colorCode, "").trim()

    private fun interactive(component: Component): Boolean {
        val style = component.style()
        if (style.clickEvent() != null || style.hoverEvent() != null) {
            return true
        }
        return component.children().any { interactive(it) }
    }
}
