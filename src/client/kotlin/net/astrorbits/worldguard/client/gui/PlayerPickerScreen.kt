package net.astrorbits.worldguard.client.gui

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
 * 在线玩家选择器：列出当前服务器里的玩家名，选中一行后再点「完成」回填到成员输入框。
 *
 * 列表来自客户端自己的玩家表（`level.players()`），因此只包含当前在线的人；
 * 手动输入名字仍然可用，这里只是省去记名字的麻烦。
 * 与 flag 选择器一致：选中行只更新选中状态，「完成」才确认，「取消」或关闭视为放弃。
 */
class PlayerPickerScreen(
    private val region: RegionView,
    private val data: RegionListS2C?,
) : Screen(Component.translatable("worldguard.gui.members.picker.title")) {
    private var list: PlayerList? = null
    private var picked: String? = null
    private var doneButton: Button? = null

    private val names: List<String> = Minecraft.getInstance().level?.players()
        ?.map { it.gameProfile.name }
        ?.distinct()
        ?.sorted()
        .orEmpty()

    override fun init() {
        val search = EditBox(font, width / 2 - 150, 24, 300, 20, Component.translatable("worldguard.gui.members.picker.search"))
        search.setHint(Component.translatable("worldguard.gui.members.picker.search"))
        search.setResponder { text ->
            val needle = text.trim().lowercase()
            list?.replace(if (needle.isEmpty()) names else names.filter { it.lowercase().contains(needle) })
        }
        addRenderableWidget(search)

        val widget = PlayerList(width, (height - 96).coerceAtLeast(40), 48)
        list = widget
        widget.replace(names)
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

    /** 把选中的玩家名带回成员输入框；[name] 为 null 表示取消。 */
    private fun confirm() {
        backToSettings(picked)
    }

    private fun backToSettings(name: String?) {
        minecraft?.gui?.setScreen(
            RegionSettingsScreen(region, data, WgTab.MEMBERS, initialMemberName = name.orEmpty()),
        )
    }

    override fun onClose() {
        backToSettings(null)
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        graphics.text(font, title, width / 2 - font.width(title) / 2, 8, 0xFFFFFFFF.toInt())
        if (names.isEmpty()) {
            val text = Component.translatable("worldguard.gui.members.picker.empty")
            graphics.text(font, text, width / 2 - font.width(text) / 2, height / 2 - 10, 0xFFA0A0A0.toInt())
        }
    }

    private inner class PlayerList(width: Int, height: Int, y: Int) :
        ObjectSelectionList<PlayerList.PlayerEntry>(Minecraft.getInstance(), width, height, y, 18) {
        override fun getRowWidth(): Int = 300

        override fun setSelected(selected: PlayerEntry?) {
            super.setSelected(selected)
            picked = selected?.name
            doneButton?.active = selected != null
        }

        fun replace(players: List<String>) {
            replaceEntries(players.map { PlayerEntry(it) })
        }

        inner class PlayerEntry(val name: String) : Entry<PlayerEntry>() {
            override fun extractContent(
                graphics: GuiGraphicsExtractor,
                mouseX: Int,
                mouseY: Int,
                hovered: Boolean,
                partialTick: Float,
            ) {
                val font = Minecraft.getInstance().font
                val textY = contentY + (contentHeight - font.lineHeight) / 2
                graphics.text(font, Component.literal(name), contentX, textY, 0xFFFFFFFF.toInt())
            }

            override fun getNarration(): Component = Component.literal(name)
        }
    }
}
