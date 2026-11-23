package net.astrorbits.worldguard.client.gui

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * 新建区域的小对话框：填一个区域 id，确认后以玩家身份执行 `/rg define <id>`。
 *
 * 选区来自玩家当前的 WorldEdit 会话，服务端会自行校验体积与数量上限。
 */
class DefineRegionScreen : Screen(Component.translatable("worldguard.gui.define.title")) {
    private var box: EditBox? = null

    override fun init() {
        val center = width / 2
        val field = EditBox(font, center - 100, height / 2 - 20, 200, 20, Component.translatable("worldguard.gui.define.name"))
        field.setMaxLength(64)
        field.setHint(Component.translatable("worldguard.gui.define.name"))
        box = field
        addRenderableWidget(field)

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.define.confirm")) {
                val id = box?.value?.trim().orEmpty()
                if (id.isNotEmpty()) {
                    minecraft?.player?.connection?.sendCommand("rg define $id")
                    minecraft?.gui?.setScreen(RegionListScreen())
                }
            }.bounds(center - 100, height / 2 + 6, 98, 20).build(),
        )

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.button.cancel")) {
                minecraft?.gui?.setScreen(RegionListScreen())
            }.bounds(center + 2, height / 2 + 6, 98, 20).build(),
        )
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        graphics.text(font, title, width / 2 - font.width(title) / 2, height / 2 - 40, 0xFFFFFFFF.toInt())
        graphics.text(
            font,
            Component.translatable("worldguard.gui.define.hint"),
            width / 2 - 100,
            height / 2 - 4,
            0xFFA0A0A0.toInt(),
        )
    }
}
