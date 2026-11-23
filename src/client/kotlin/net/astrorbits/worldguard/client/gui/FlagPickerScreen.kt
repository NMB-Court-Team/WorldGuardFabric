package net.astrorbits.worldguard.client.gui

import net.astrorbits.worldguard.network.FlagView
import net.astrorbits.worldguard.network.RegionListS2C
import net.astrorbits.worldguard.network.RegionView
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.ObjectSelectionList
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * flag 选择器：列出服务端下发的 flag 目录（名称与类型），选中一行后再点「完成」确认。
 *
 * 目录由服务端从 `FlagRegistry` 导出，客户端不硬编码 flag 名称。
 * 无论确认还是取消，都回到设置界面的 Flag 页签：确认时带回选中的 flag 与它的首个候选值，
 * 取消时带回进入本界面前已经填好的名称与值。
 */
class FlagPickerScreen(
    private val catalog: List<FlagView>,
    private val region: RegionView,
    private val data: RegionListS2C?,
    private val currentFlagName: String = "",
    private val currentFlagValue: String = "",
) : Screen(Component.translatable("worldguard.gui.flag.picker.title")) {
    private var list: FlagList? = null
    private var picked: FlagView? = null
    private var doneButton: Button? = null

    override fun init() {
        val search = EditBox(font, width / 2 - 150, 24, 300, 20, Component.translatable("worldguard.gui.flag.picker.search"))
        search.setHint(Component.translatable("worldguard.gui.flag.picker.search"))
        search.setResponder { text ->
            val needle = text.trim().lowercase()
            list?.replace(if (needle.isEmpty()) catalog else catalog.filter { it.name.lowercase().contains(needle) })
        }
        addRenderableWidget(search)

        val widget = FlagList(width, (height - 96).coerceAtLeast(40), 48)
        list = widget
        widget.replace(catalog)
        addRenderableWidget(widget)

        doneButton = addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.button.done")) { confirm() }
                .bounds(width / 2 - 155, height - 26, 150, 20)
                .build(),
        )
        doneButton?.active = picked != null

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.button.cancel")) { backToSettings(null) }
                .bounds(width / 2 + 5, height - 26, 150, 20)
                .build(),
        )
    }

    /** 把选中的 flag 带回设置界面；[flag] 为 null 表示用户取消。 */
    private fun confirm() {
        backToSettings(picked)
    }

    private fun backToSettings(flag: FlagView?) {
        val name = flag?.name ?: currentFlagName
        val value = flag?.suggestions?.firstOrNull() ?: currentFlagValue
        minecraft?.gui?.setScreen(
            RegionSettingsScreen(
                region,
                data,
                WgTab.FLAGS,
                initialFlagName = name,
                initialFlagValue = value,
            ),
        )
    }

    override fun onClose() {
        backToSettings(null)
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        graphics.text(font, title, width / 2 - font.width(title) / 2, 8, 0xFFFFFFFF.toInt())
    }

    private inner class FlagList(width: Int, height: Int, y: Int) :
        ObjectSelectionList<FlagList.FlagEntry>(Minecraft.getInstance(), width, height, y, 18) {
        override fun getRowWidth(): Int = 300

        override fun setSelected(entry: FlagEntry?) {
            super.setSelected(entry)
            picked = entry?.flag
            doneButton?.active = entry != null
        }

        fun replace(flags: List<FlagView>) {
            replaceEntries(flags.map { FlagEntry(it) })
        }

        inner class FlagEntry(val flag: FlagView) : Entry<FlagEntry>() {
            override fun extractContent(
                graphics: GuiGraphicsExtractor,
                mouseX: Int,
                mouseY: Int,
                hovered: Boolean,
                partialTick: Float,
            ) {
                val font = Minecraft.getInstance().font
                val textY = contentY + (contentHeight - font.lineHeight) / 2
                graphics.text(font, Component.literal(flag.name), contentX, textY, 0xFFFFAA00.toInt())
                val kind = Component.literal(flag.kind)
                graphics.text(font, kind, contentX + contentWidth - font.width(kind), textY, 0xFFA0A0A0.toInt())
            }

            override fun getNarration(): Component = Component.literal(flag.name)
        }
    }
}
