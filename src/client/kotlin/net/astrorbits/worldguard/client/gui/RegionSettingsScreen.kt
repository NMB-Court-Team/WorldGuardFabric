package net.astrorbits.worldguard.client.gui

import net.astrorbits.worldguard.network.RegionListS2C
import net.astrorbits.worldguard.network.RegionView
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.narration.NarratedElementType
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.sounds.SoundManager
import net.minecraft.resources.Identifier
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * 单个区域的设置界面：三个页签（详情 / 成员 / Flag）+ 顶部返回按钮与底部完成按钮。
 *
 * 所有写操作都转成 `/rg …` 命令交给服务端执行；界面本身只读 [RegionView]。
 */
class RegionSettingsScreen(
    private val region: RegionView,
    private val data: RegionListS2C?,
    initialFlagName: String = "",
    initialFlagValue: String = "",
) : Screen(Component.translatable("worldguard.gui.detail.title")) {
    private enum class Tab { DETAIL, MEMBERS, FLAGS }

    private var tab = Tab.DETAIL
    private var flagName = initialFlagName
    private var flagValue = initialFlagValue
    private var flagBox: EditBox? = null
    private var valueBox: EditBox? = null
    private var newMemberName = ""
    private var newMemberIsOwner = false
    private var refreshTicks = -1

    override fun init() {
        val center = width / 2
        val tabWidth = 100
        var x = center - (tabWidth * 3 + 4) / 2
        for (entry in Tab.entries) {
            addRenderableWidget(
                WgTabButton(x, 34, tabWidth, 20, tabLabel(entry), entry == tab) { switchTab(entry) },
            )
            x += tabWidth + 2
        }

        when (tab) {
            Tab.DETAIL -> Unit
            Tab.MEMBERS -> addMemberButtons(center)
            Tab.FLAGS -> addFlagWidgets(center)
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

    private fun tabLabel(entry: Tab): Component = when (entry) {
        Tab.DETAIL -> Component.translatable("worldguard.gui.tab.detail")
        Tab.MEMBERS -> Component.translatable("worldguard.gui.tab.members")
        Tab.FLAGS -> Component.translatable("worldguard.gui.tab.flags")
    }

    private fun switchTab(entry: Tab) {
        tab = entry
        clearWidgets()
        init()
    }

    private fun ownerRow(index: Int): Int = MEMBERS_TOP + 14 + index * 16

    private fun memberHeaderRow(view: RegionView): Int =
        ownerRow(view.ownerNames.take(MAX_MEMBER_ROWS).size.coerceAtLeast(1) - 1) + 22

    private fun memberRow(view: RegionView, index: Int): Int = memberHeaderRow(view) + 14 + index * 16

    private fun addMemberButtons(center: Int) {
        for ((index, name) in region.ownerNames.take(MAX_MEMBER_ROWS).withIndex()) {
            addRenderableWidget(
                Button.builder(Component.translatable("worldguard.gui.button.remove")) {
                    sendCommand("rg removeowner ${region.id} $name")
                }.bounds(center + 94, ownerRow(index) - 1, 56, 14).build(),
            )
        }
        for ((index, name) in region.memberNames.take(MAX_MEMBER_ROWS).withIndex()) {
            addRenderableWidget(
                Button.builder(Component.translatable("worldguard.gui.button.remove")) {
                    sendCommand("rg removemember ${region.id} $name")
                }.bounds(center + 94, memberRow(region, index) - 1, 56, 14).build(),
            )
        }

        val fieldY = MEMBER_FIELD_Y
        val nameBox = EditBox(font, center - 150, fieldY, 170, 20, Component.translatable("worldguard.gui.members.name"))
        nameBox.value = newMemberName
        nameBox.setResponder { newMemberName = it }
        addRenderableWidget(nameBox)

        addRenderableWidget(
            Button.builder(roleLabel()) {
                newMemberIsOwner = !newMemberIsOwner
                clearWidgets()
                init()
            }.bounds(center + 24, fieldY, 110, 20).build(),
        )

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.members.add")) {
                if (newMemberName.isNotBlank()) {
                    val verb = if (newMemberIsOwner) "addowner" else "addmember"
                    sendCommand("rg $verb ${region.id} $newMemberName")
                    newMemberName = ""
                    clearWidgets()
                    init()
                }
            }.bounds(center - 150, fieldY + 24, 130, 20).build(),
        )

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.members.clear")) {
                sendCommand("rg removemember ${region.id} -a")
                sendCommand("rg removeowner ${region.id} -a -y")
            }.bounds(center - 14, fieldY + 24, 120, 20).build(),
        )
    }

    private companion object {
        const val MAX_MEMBER_ROWS = 3
        const val MEMBERS_TOP = 64
        const val MEMBER_FIELD_Y = 208
        const val MAX_FLAG_ROWS = 4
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
                    scheduleRefresh()
                }.bounds(center + 94, rowY, 16, 14).build(),
            )
        }

        flagBox = EditBox(font, center - 150, 150, 180, 20, Component.translatable("worldguard.gui.flag.name"))
        flagBox?.value = flagName
        flagBox?.setResponder { flagName = it }
        flagBox?.let { addRenderableWidget(it) }

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.flag.pick")) {
                minecraft?.gui?.setScreen(FlagPickerScreen(data?.flagCatalog.orEmpty(), region, data))
            }.bounds(center + 34, 150, 20, 20).build(),
        )

        valueBox = EditBox(font, center - 150, 184, 180, 20, Component.translatable("worldguard.gui.flag.value"))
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
            }.bounds(center + 34, 184, 20, 20).build(),
        )

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.flag.set")) {
                if (flagName.isNotBlank()) {
                    sendCommand("rg flag ${region.id} $flagName $flagValue".trim())
                    scheduleRefresh()
                }
            }.bounds(center - 150, 210, 90, 20).build(),
        )

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.flag.clear")) {
                if (flagName.isNotBlank()) {
                    sendCommand("rg flag ${region.id} $flagName")
                    scheduleRefresh()
                }
            }.bounds(center - 56, 210, 90, 20).build(),
        )
    }

    /** 服务端下发目录里该 flag 的类型与候选值，拼成一行提示。 */
    private fun flagHint(): String {
        val entry = data?.flagCatalog?.firstOrNull { it.name == flagName } ?: return ""
        if (entry.suggestions.isEmpty()) return entry.kind
        return "${entry.kind}: ${entry.suggestions.joinToString(", ")}"
    }

    private fun scheduleRefresh() {
        refreshTicks = 20
    }

    private fun sendCommand(command: String) {
        minecraft?.player?.connection?.sendCommand(command)
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        val center = width / 2
        graphics.text(font, Component.literal(region.id), center - font.width(region.id) / 2, 14, 0xFFFFAA00.toInt())

        var y = 66
        when (tab) {
            Tab.DETAIL -> {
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
            Tab.MEMBERS -> {
                graphics.text(font, Component.translatable("worldguard.gui.members.owners"), center - 150, MEMBERS_TOP, 0xFFA0A0A0.toInt())
                for ((index, name) in region.ownerNames.take(MAX_MEMBER_ROWS).withIndex()) {
                    graphics.text(font, Component.literal(name), center - 140, ownerRow(index) + 3, 0xFFFFFFFF.toInt())
                }
                val memberHeader = memberHeaderRow(region)
                graphics.text(
                    font,
                    Component.translatable("worldguard.gui.members.members"),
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
                    146,
                    0xFFA0A0A0.toInt(),
                )
            }
            Tab.FLAGS -> {
                if (region.flags.isEmpty()) {
                    graphics.text(
                        font,
                        Component.translatable("worldguard.gui.flags.empty"),
                        center - 150,
                        66,
                        0xFFA0A0A0.toInt(),
                    )
                }
                graphics.text(font, Component.translatable("worldguard.gui.flag.name"), center - 150, 140, 0xFFA0A0A0.toInt())
                graphics.text(font, Component.translatable("worldguard.gui.flag.value"), center - 150, 174, 0xFFA0A0A0.toInt())
                val hint = flagHint()
                if (hint.isNotEmpty()) {
                    graphics.text(font, Component.literal(hint), center - 150, 234, 0xFFA0A0A0.toInt())
                }
            }
        }
    }

    private fun line(graphics: GuiGraphicsExtractor, y: Int, key: String, value: String): Int {
        val center = width / 2
        graphics.text(font, Component.translatable(key), center - 150, y, 0xFFA0A0A0.toInt())
        graphics.text(font, Component.literal(value), center - 60, y, 0xFFFFFFFF.toInt())
        return y + 16
    }
}
/**
 * 原版 `TabNavigationBar` 的页签按钮：按状态选 `widget/tab*` 精灵绘制，选中页签用白字。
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
        val font = Minecraft.getInstance().font
        val color = if (selected) 0xFFFFFFFF.toInt() else 0xFFC0C0C0.toInt()
        graphics.text(font, message, x + (width - font.width(message)) / 2, y + 6, color)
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