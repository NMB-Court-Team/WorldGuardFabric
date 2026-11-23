package net.astrorbits.worldguard.client.gui

import net.astrorbits.worldguard.client.RegionGuiClient
import net.astrorbits.worldguard.network.RegionListS2C
import net.astrorbits.worldguard.network.RegionView
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.narration.NarratedElementType
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.sounds.SoundManager
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import org.lwjgl.glfw.GLFW

/** 设置界面的三个页签。 */
enum class WgTab { DETAIL, MEMBERS, FLAGS }

/**
 * 单个区域的设置界面：三个页签（详情 / 成员 / Flag）+ 顶部返回按钮与底部完成按钮。
 *
 * 所有写操作都转成 `/rg …` 命令交给服务端执行；界面本身只读 [RegionView]。
 * 命令执行后界面调用 [RegionGuiClient.request] 重新请求，回包在 [onRegionData] 里按当前页签重建控件；此外界面每秒也主动请求一次，因此无需关闭重开。
 */
class RegionSettingsScreen(
    private var region: RegionView,
    private var data: RegionListS2C?,
    private var tab: WgTab = WgTab.DETAIL,
    initialFlagName: String = "",
    initialFlagValue: String = "",
    initialMemberName: String = "",
) : Screen(Component.translatable("worldguard.gui.detail.title")), RegionDataListener {
    private var flagName = initialFlagName
    private var flagValue = initialFlagValue
    private var flagBox: EditBox? = null
    private var valueBox: EditBox? = null
    private var newMemberName = initialMemberName
    private var newMemberIsOwner = false
    private var refreshTicks = REFRESH_INTERVAL
    private var memberBox: EditBox? = null
    private var onlineNames: List<String> = emptyList()
    private var suggestions: List<String> = emptyList()
    private var pendingRebuild = false

    override fun init() {
        val center = width / 2
        onlineNames = minecraft?.level?.players()
            ?.map { it.gameProfile.name }
            ?.filter { it.isNotBlank() }
            ?.distinct()
            ?.sorted()
            .orEmpty()
        var x = center - (TAB_WIDTH * 3 + TAB_GAP * 2) / 2
        for (entry in WgTab.entries) {
            addRenderableWidget(
                WgTabButton(x, TAB_Y, TAB_WIDTH, TAB_HEIGHT, tabLabel(entry), entry == tab) { switchTab(entry) },
            )
            x += TAB_WIDTH + TAB_GAP
        }

        when (tab) {
            WgTab.DETAIL -> Unit
            WgTab.MEMBERS -> addMemberButtons(center)
            WgTab.FLAGS -> addFlagWidgets(center)
        }

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.button.done")) {
                minecraft?.gui?.setScreen(RegionListScreen())
            }.bounds(center - 75, height - 60, 150, 20).build(),
        )

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.button.back")) {
                minecraft?.gui?.setScreen(RegionListScreen())
            }.bounds(center - 150, 8, 60, 20).build(),
        )
    }

    /** 回包后按当前页签重建控件；区域已不存在（被删除）时退回列表界面。 */
    override fun onRegionData(payload: RegionListS2C) {
        data = payload
        val current = payload.regions.firstOrNull { it.id == region.id }
        if (current == null) {
            minecraft?.gui?.setScreen(RegionListScreen())
            return
        }
        if (current == region) {
            return
        }
        region = current
        if (isTyping()) {
            pendingRebuild = true
            return
        }
        clearWidgets()
        init()
    }

    /** 任意输入框获得焦点时视为「正在输入」，此时不重建控件以免打断输入。 */
    private fun isTyping(): Boolean =
        flagBox?.isFocused == true || valueBox?.isFocused == true || memberBox?.isFocused == true

    /** 根据当前输入筛选在线玩家：先前缀匹配、再包含匹配，并排除区域里已有的人。 */
    private fun refreshSuggestions() {
        val input = newMemberName.trim()
        if (input.isEmpty()) {
            suggestions = emptyList()
            return
        }
        val taken = (region.ownerNames + region.memberNames).toSet()
        val pool = onlineNames.filter { it !in taken }
        val prefix = pool.filter { it.startsWith(input, ignoreCase = true) }
        val contains = pool.filter { !it.startsWith(input, ignoreCase = true) && it.contains(input, ignoreCase = true) }
        suggestions = (prefix + contains).take(MAX_SUGGESTIONS)
    }

    /**
     * 建议列表的显示区域，未显示时返回 null。
     *
     * 列表画在输入框上方：下方是「Role / Add / Remove all」按钮，画在下面会挡住并吞掉点击。
     * 返回 `[左, 顶边, 宽, 行高]`，顶边随行数向上浮动。
     */
    private fun suggestionArea(): IntArray? {
        if (suggestions.isEmpty()) return null
        if (tab != WgTab.MEMBERS) return null
        if (memberBox?.isFocused != true) return null
        val top = MEMBER_FIELD_Y - 18 - suggestions.size * SUGGESTION_ROW_HEIGHT
        return intArrayOf(width / 2 - 150, top, 264, SUGGESTION_ROW_HEIGHT)
    }

    private fun acceptSuggestion(name: String) {
        newMemberName = name
        memberBox?.value = name
        suggestions = emptyList()
        memberBox?.setFocused(true)
    }

    override fun tick() {
        super.tick()
        if (pendingRebuild && !isTyping()) {
            pendingRebuild = false
            clearWidgets()
            init()
            return
        }
        if (isTyping()) {
            return
        }
        if (refreshTicks > 0) {
            refreshTicks--
            if (refreshTicks == 0) {
                RegionGuiClient.request()
                refreshTicks = REFRESH_INTERVAL
            }
        }
    }

    override fun mouseClicked(event: MouseButtonEvent, doubled: Boolean): Boolean {
        val area = suggestionArea()
        if (area != null && event.button() == 0) {
            val row = ((event.y() - area[1]) / area[3]).toInt()
            if (event.x() >= area[0] && event.x() < area[0] + area[2] && row in suggestions.indices) {
                acceptSuggestion(suggestions[row])
                return true
            }
        }
        return super.mouseClicked(event, doubled)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (suggestions.isNotEmpty() && memberBox?.isFocused == true) {
            when (event.key()) {
                GLFW.GLFW_KEY_TAB, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                    acceptSuggestion(suggestions.first())
                    return true
                }
                GLFW.GLFW_KEY_ESCAPE -> {
                    suggestions = emptyList()
                    return true
                }
            }
        }
        return super.keyPressed(event)
    }

    private fun tabLabel(entry: WgTab): Component = when (entry) {
        WgTab.DETAIL -> Component.translatable("worldguard.gui.tab.detail")
        WgTab.MEMBERS -> Component.translatable("worldguard.gui.tab.members")
        WgTab.FLAGS -> Component.translatable("worldguard.gui.tab.flags")
    }

    private fun switchTab(entry: WgTab) {
        tab = entry
        clearWidgets()
        init()
    }

    private fun ownerRow(index: Int): Int = MEMBERS_TOP + 12 + index * 14

    private fun memberHeaderRow(view: RegionView): Int =
        ownerRow(view.ownerNames.take(MAX_MEMBER_ROWS).size.coerceAtLeast(1) - 1) + 18

    private fun memberRow(view: RegionView, index: Int): Int = memberHeaderRow(view) + 12 + index * 14

    private fun addMemberButtons(center: Int) {
        for ((index, name) in region.ownerNames.take(MAX_MEMBER_ROWS).withIndex()) {
            addRenderableWidget(
                Button.builder(Component.translatable("worldguard.gui.button.remove")) {
                    sendCommand("rg removeowner ${region.id} $name")
                    refreshSoon()
                }.bounds(center + 94, ownerRow(index) - 2, 56, 14).build(),
            )
        }
        for ((index, name) in region.memberNames.take(MAX_MEMBER_ROWS).withIndex()) {
            addRenderableWidget(
                Button.builder(Component.translatable("worldguard.gui.button.remove")) {
                    sendCommand("rg removemember ${region.id} $name")
                    refreshSoon()
                }.bounds(center + 94, memberRow(region, index) - 2, 56, 14).build(),
            )
        }

        val fieldY = MEMBER_FIELD_Y
        val nameBox = EditBox(font, center - 150, fieldY, 170, 20, Component.translatable("worldguard.gui.members.name"))
        nameBox.setHint(Component.translatable("worldguard.gui.members.hint"))
        nameBox.value = newMemberName
        nameBox.setResponder {
            newMemberName = it
            refreshSuggestions()
        }
        memberBox = nameBox
        addRenderableWidget(nameBox)

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.members.online")) {
                minecraft?.gui?.setScreen(PlayerPickerScreen(region, data))
            }.bounds(center + 24, fieldY, 110, 20).build(),
        )

        addRenderableWidget(
            Button.builder(roleLabel()) {
                newMemberIsOwner = !newMemberIsOwner
                clearWidgets()
                init()
            }.bounds(center - 150, fieldY + 24, 130, 20).build(),
        )

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.members.add")) {
                if (newMemberName.isNotBlank()) {
                    val verb = if (newMemberIsOwner) "addowner" else "addmember"
                    sendCommand("rg $verb ${region.id} $newMemberName")
                    newMemberName = ""
                    refreshSoon()
                    clearWidgets()
                    init()
                }
            }.bounds(center - 14, fieldY + 24, 130, 20).build(),
        )

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.members.clear")) {
                sendCommand("rg removemember ${region.id} -a")
                sendCommand("rg removeowner ${region.id} -a -y")
                refreshSoon()
            }.bounds(center - 150, fieldY + 48, 264, 20).build(),
        )
    }

    private fun roleLabel(): Component = Component.translatable(
        if (newMemberIsOwner) "worldguard.gui.members.role.owner" else "worldguard.gui.members.role.member",
    )

    private fun addFlagWidgets(center: Int) {
        // 已有 flag 每行一个按钮：点行回填名称与值，右侧 × 直接清除。
        for ((index, flag) in region.flags.take(MAX_FLAG_ROWS).withIndex()) {
            val rowY = 62 + index * 16
            addRenderableWidget(
                Button.builder(Component.literal("${flag.name}: ${flag.value}")) {
                    flagName = flag.name
                    flagValue = flag.value
                    flagBox?.value = flagName
                    valueBox?.value = flagValue
                }.bounds(center - 150, rowY, 240, 14).build(),
            )
            addRenderableWidget(
                Button.builder(Component.literal("x")) {
                    sendCommand("rg flag ${region.id} ${flag.name}")
                    refreshSoon()
                }.bounds(center + 94, rowY, 16, 14).build(),
            )
        }

        flagBox = EditBox(font, center - 150, FLAG_NAME_Y + 10, 180, 20, Component.translatable("worldguard.gui.flag.name"))
        flagBox?.setHint(Component.translatable("worldguard.gui.flag.name.hint"))
        flagBox?.value = flagName
        flagBox?.setResponder { flagName = it }
        flagBox?.let { addRenderableWidget(it) }

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.flag.pick")) {
                minecraft?.gui?.setScreen(
                    FlagPickerScreen(data?.flagCatalog.orEmpty(), region, data, flagName, flagValue),
                )
            }.bounds(center + 34, FLAG_NAME_Y + 10, 20, 20).build(),
        )

        valueBox = EditBox(font, center - 150, FLAG_VALUE_Y + 10, 180, 20, Component.translatable("worldguard.gui.flag.value"))
        valueBox?.setHint(Component.translatable("worldguard.gui.flag.value.hint"))
        valueBox?.value = flagValue
        valueBox?.setResponder { flagValue = it }
        valueBox?.let { addRenderableWidget(it) }

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.flag.next")) {
                val suggestions = data?.flagCatalog?.firstOrNull { it.name == flagName }?.suggestions.orEmpty()
                if (suggestions.isNotEmpty()) {
                    val index = suggestions.indexOf(flagValue)
                    flagValue = suggestions[(index + 1) % suggestions.size]
                    valueBox?.value = flagValue
                }
            }.bounds(center + 34, FLAG_VALUE_Y + 10, 20, 20).build(),
        )

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.flag.set")) {
                if (flagName.isNotBlank()) {
                    sendCommand("rg flag ${region.id} $flagName $flagValue".trim())
                    refreshSoon()
                }
            }.bounds(center - 150, FLAG_ACTION_Y, 90, 20).build(),
        )

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.flag.clear")) {
                if (flagName.isNotBlank()) {
                    sendCommand("rg flag ${region.id} $flagName")
                    refreshSoon()
                }
            }.bounds(center - 56, FLAG_ACTION_Y, 90, 20).build(),
        )
    }

    /** 服务端下发目录里该 flag 的类型与候选值，拼成一行提示。 */
    private fun flagHint(): String {
        val entry = data?.flagCatalog?.firstOrNull { it.name == flagName } ?: return ""
        if (entry.suggestions.isEmpty()) return entry.kind
        return "${entry.kind}: ${entry.suggestions.joinToString(", ")}"
    }

    private fun refreshSoon() {
        refreshTicks = 1
    }

    private fun sendCommand(command: String) {
        minecraft?.player?.connection?.sendCommand(command)
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        val center = width / 2
        graphics.text(font, Component.literal(region.id), center - font.width(region.id) / 2, 14, 0xFFFFAA00.toInt())

        when (tab) {
            WgTab.DETAIL -> {
                var y = 66
                y = line(graphics, y, "worldguard.gui.detail.type", region.type)
                y = line(graphics, y, "worldguard.gui.detail.priority", region.priority.toString())
                y = line(graphics, y, "worldguard.gui.detail.parent", region.parent.ifEmpty { "-" })
                y = line(
                    graphics,
                    y,
                    "worldguard.gui.detail.bounds",
                    "(${region.minX}, ${region.minY}, ${region.minZ}) -> (${region.maxX}, ${region.maxY}, ${region.maxZ})",
                )
                line(graphics, y, "worldguard.gui.detail.flags", region.flags.size.toString())
            }
            WgTab.MEMBERS -> {
                graphics.text(
                    font,
                    Component.translatable("worldguard.gui.members.owners").append(" (${region.owners})"),
                    center - 150,
                    MEMBERS_TOP,
                    0xFFA0A0A0.toInt(),
                )
                for ((index, name) in region.ownerNames.take(MAX_MEMBER_ROWS).withIndex()) {
                    graphics.text(font, Component.literal(name), center - 140, ownerRow(index) + 3, 0xFFFFFFFF.toInt())
                }
                val memberHeader = memberHeaderRow(region)
                graphics.text(
                    font,
                    Component.translatable("worldguard.gui.members.members").append(" (${region.members})"),
                    center - 150,
                    memberHeader,
                    0xFFA0A0A0.toInt(),
                )
                for ((index, name) in region.memberNames.take(MAX_MEMBER_ROWS).withIndex()) {
                    graphics.text(font, Component.literal(name), center - 140, memberRow(region, index) + 3, 0xFFFFFFFF.toInt())
                }
                if (region.ownerNames.isEmpty() && region.memberNames.isEmpty()) {
                    graphics.text(
                        font,
                        Component.translatable("worldguard.gui.members.empty"),
                        center - 150,
                        memberHeader + 14,
                        0xFFA0A0A0.toInt(),
                    )
                }
                graphics.text(
                    font,
                    Component.translatable("worldguard.gui.members.name"),
                    center - 150,
                    MEMBER_FIELD_Y - 10,
                    0xFFA0A0A0.toInt(),
                )
                drawSuggestions(graphics, mouseX, mouseY)
            }
            WgTab.FLAGS -> {
                if (region.flags.isEmpty()) {
                    graphics.text(
                        font,
                        Component.translatable("worldguard.gui.flags.empty"),
                        center - 150,
                        66,
                        0xFFA0A0A0.toInt(),
                    )
                }
                graphics.text(font, Component.translatable("worldguard.gui.flag.name"), center - 150, FLAG_NAME_Y, 0xFFA0A0A0.toInt())
                graphics.text(font, Component.translatable("worldguard.gui.flag.value"), center - 150, FLAG_VALUE_Y, 0xFFA0A0A0.toInt())
                val hint = flagHint()
                if (hint.isNotEmpty()) {
                    graphics.text(font, Component.literal(hint), center - 150, FLAG_ACTION_Y + 26, 0xFFA0A0A0.toInt())
                }
            }
        }
    }

    /** 在成员输入框上方画在线玩家建议列表；最多 [MAX_SUGGESTIONS] 行。 */
    private fun drawSuggestions(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val area = suggestionArea() ?: return
        val px = area[0]
        val py = area[1]
        val widthPx = area[2]
        val rowHeight = area[3]
        val bottom = py + suggestions.size * rowHeight
        graphics.fill(px - 1, py - 1, px + widthPx + 1, bottom + 1, 0xFF000000.toInt())
        graphics.fill(px, py, px + widthPx, bottom, 0xFF202020.toInt())
        for ((index, name) in suggestions.withIndex()) {
            val rowY = py + index * rowHeight
            val hovered = mouseX in px until px + widthPx && mouseY in rowY until rowY + rowHeight
            if (hovered) {
                graphics.fill(px, rowY, px + widthPx, rowY + rowHeight, 0xFF3A3A3A.toInt())
            }
            graphics.text(font, Component.literal(name), px + 4, rowY + 2, 0xFFFFFFFF.toInt())
        }
    }

    private fun line(graphics: GuiGraphicsExtractor, y: Int, key: String, value: String): Int {
        val center = width / 2
        graphics.text(font, Component.translatable(key), center - 150, y, 0xFFA0A0A0.toInt())
        graphics.text(font, Component.literal(value), center - 60, y, 0xFFFFFFFF.toInt())
        return y + 16
    }

    private companion object {
        const val TAB_Y = 32
        const val TAB_WIDTH = 100
        const val TAB_HEIGHT = 24
        const val TAB_GAP = 2

        const val MAX_MEMBER_ROWS = 2
        const val MEMBERS_TOP = 64
        const val MEMBER_FIELD_Y = 186

        const val MAX_FLAG_ROWS = 3

        const val MAX_SUGGESTIONS = 4
        const val SUGGESTION_ROW_HEIGHT = 12

        /** 设置界面也每秒重新请求一次，保证别处改过的数据能及时反映出来。 */
        const val REFRESH_INTERVAL = 20
        const val FLAG_NAME_Y = 122
        const val FLAG_VALUE_Y = 158
        const val FLAG_ACTION_Y = 192
    }
}

/**
 * 仿照原版 `TabNavigationBar` 的页签按钮：按状态选 `widget/tab*` 精灵绘制。
 *
 * 选中页签先用深色填充内部再接一条下划线，文字整体上移 2 像素——这与原版 `MenuTabBar` 的处理一致，
 * 未选中页签的文字因此不会超出页签本身。
 */
private class WgTabButton(
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    label: Component,
    private val selected: Boolean,
    private val onPress: () -> Unit,
) : AbstractWidget(x, y, width, height, label) {
    override fun extractWidgetRenderState(
        graphics: GuiGraphicsExtractor,
        mouseX: Int,
        mouseY: Int,
        partialTick: Float,
    ) {
        val hovered = isHovered
        val sprite = when {
            selected && hovered -> SPRITE_SELECTED_HIGHLIGHTED
            selected -> SPRITE_SELECTED
            hovered -> SPRITE_HIGHLIGHTED
            else -> SPRITE
        }
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, width, height)
        if (selected) {
            // 选中页签盖住下方内容，避免文字与界面内容互相透出。
            graphics.fill(x + 2, y + 2, x + width - 2, y + height, 0xFF1A1A1A.toInt())
            val underlineWidth = minOf(Minecraft.getInstance().font.width(message), width - 4)
            val underlineLeft = x + (width - underlineWidth) / 2
            graphics.fill(underlineLeft, y + height - 2, underlineLeft + underlineWidth, y + height - 1, 0xFFFFFFFF.toInt())
        }
        val font = Minecraft.getInstance().font
        val color = if (selected) 0xFFFFFFFF.toInt() else 0xFFC0C0C0.toInt()
        val textY = y + if (selected) 7 else 9
        graphics.text(font, message, x + (width - font.width(message)) / 2, textY, color)
    }

    override fun onClick(event: MouseButtonEvent, doubled: Boolean) {
        onPress()
    }

    override fun updateWidgetNarration(output: NarrationElementOutput) {
        output.add(NarratedElementType.TITLE, message)
    }

    override fun playDownSound(soundManager: SoundManager) {
        playButtonClickSound(soundManager)
    }

    private companion object {
        val SPRITE: Identifier = Identifier.withDefaultNamespace("widget/tab")
        val SPRITE_SELECTED: Identifier = Identifier.withDefaultNamespace("widget/tab_selected")
        val SPRITE_HIGHLIGHTED: Identifier = Identifier.withDefaultNamespace("widget/tab_highlighted")
        val SPRITE_SELECTED_HIGHLIGHTED: Identifier =
            Identifier.withDefaultNamespace("widget/tab_selected_highlighted")
    }
}
