package net.astrorbits.worldguard.client.gui

import net.astrorbits.worldguard.client.RegionGuiClient
import net.astrorbits.worldguard.network.RegionListS2C
import net.astrorbits.worldguard.network.RegionView
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * 删除区域前的确认界面。
 *
 * 「删除」是危险操作，因此列表界面的 Delete 按钮只负责打开本界面；
 * 只有在这里再点一次「删除」才会以玩家身份执行 `rg remove <id>`，点「取消」或按 Esc 直接回到列表。
 */
class ConfirmDeleteRegionScreen(
    private val region: RegionView,
    private val data: RegionListS2C?,
) : Screen(Component.translatable("worldguard.gui.delete.title")) {
    override fun init() {
        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.button.delete").withStyle(ChatFormatting.RED)) { delete() }
                .bounds(width / 2 - 155, height / 2 + 30, 150, 20)
                .build(),
        )
        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.button.cancel")) { backToList() }
                .bounds(width / 2 + 5, height / 2 + 30, 150, 20)
                .build(),
        )
    }

    private fun delete() {
        minecraft?.player?.connection?.sendCommand("rg remove ${region.id}")
        RegionGuiClient.request()
        backToList()
    }

    private fun backToList() {
        minecraft?.gui?.setScreen(RegionListScreen())
    }

    override fun onClose() {
        backToList()
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        graphics.text(font, title, width / 2 - font.width(title) / 2, 70, 0xFFFFFFFF.toInt())

        val body = Component.translatable("worldguard.gui.delete.body", region.id)
        val lines = font.split(body, 300)
        var y = 100
        for (line in lines) {
            graphics.text(font, line, width / 2 - font.width(line) / 2, y, 0xFFA0A0A0.toInt())
            y += font.lineHeight + 2
        }
    }
}
