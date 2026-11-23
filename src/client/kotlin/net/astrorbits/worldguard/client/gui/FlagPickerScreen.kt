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
 * flag 选择器：列出服务端下发的 flag 目录（名称与类型），选中后回到设置界面并预填该 flag。
 *
 * 目录由服务端从 `FlagRegistry` 导出，客户端不硬编码 flag 名称。
 */
class FlagPickerScreen(
    private val catalog: List<FlagView>,
    private val region: RegionView,
    private val data: RegionListS2C?,
) : Screen(Component.translatable("worldguard.gui.flag.picker.title")) {
    private var list: FlagList? = null

    override fun init() {
        val search = EditBox(font, width / 2 - 150, 24, 300, 20, Component.translatable("worldguard.gui.search"))
        search.setResponder { text ->
            val needle = text.trim().lowercase()
            list?.replace(if (needle.isEmpty()) catalog else catalog.filter { it.name.lowercase().contains(needle) })
        }
        addRenderableWidget(search)

        val widget = FlagList(width, (height - 96).coerceAtLeast(40), 48)
        list = widget
        widget.replace(catalog)
        addRenderableWidget(widget)

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.button.cancel")) { backToSettings() }
                .bounds(width / 2 - 75, height - 26, 150, 20)
                .build(),
        )
    }

    private fun backToSettings() {
        minecraft?.gui?.setScreen(RegionSettingsScreen(region, data))
    }

    override fun onClose() {
        backToSettings()
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        graphics.text(font, title, width / 2 - font.width(title) / 2, 8, 0xFFFFFFFF.toInt())
    }

    private inner class FlagList(width: Int, height: Int, y: Int) :
        ObjectSelectionList<FlagList.FlagEntry>(Minecraft.getInstance(), width, height, y, 18) {
        override fun getRowWidth(): Int = 300

        override fun setSelected(selected: FlagEntry?) {
            super.setSelected(selected)
            selected ?: return
            minecraft?.gui?.setScreen(
                RegionSettingsScreen(
                    region,
                    data,
                    initialFlagName = selected.flag.name,
                    initialFlagValue = selected.flag.suggestions.firstOrNull() ?: "",
                ),
            )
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
                graphics.text(font, Component.literal(flag.name), contentX, contentY + 3, 0xFFFFAA00.toInt())
                val kind = Component.literal(flag.kind)
                graphics.text(font, kind, contentX + contentWidth - font.width(kind), contentY + 3, 0xFFA0A0A0.toInt())
            }

            override fun getNarration(): Component = Component.literal(flag.name)
        }
    }
}
