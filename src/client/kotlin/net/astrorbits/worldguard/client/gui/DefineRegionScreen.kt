package net.astrorbits.worldguard.client.gui

import net.astrorbits.worldguard.client.RegionGuiClient
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * 新建区域的小对话框：填一个区域 id，确认后以玩家身份执行 `/rg define <id>`。
 *
 * 选区来自玩家当前的 WorldEdit 会话，服务端会自行校验体积与数量上限。
 * 名称为 `__global__` 时改发 `/rg info __global__`：上游把 `__global__` 当作保留 id，
 * `define` 一律拒绝（`checkRegionId(..., false)`），但任何「允许全局」的子命令在区域缺失时都会
 * 按 `GlobalProtectedRegion` 现场创建它。
 */
class DefineRegionScreen : Screen(Component.translatable("worldguard.gui.define.title")) {
    private var box: EditBox? = null

    override fun init() {
        val center = width / 2
        val fieldY = height / 2 - 34
        val field = EditBox(font, center - 100, fieldY, 200, 20, Component.translatable("worldguard.gui.define.name"))
        field.setMaxLength(64)
        field.setHint(Component.translatable("worldguard.gui.define.name"))
        box = field
        addRenderableWidget(field)

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.define.confirm")) {
                val id = box?.value?.trim().orEmpty()
                if (id.isNotEmpty()) {
                    minecraft?.player?.connection?.sendCommand(
                        if (id == GLOBAL_REGION_ID) "rg info $id" else "rg define $id",
                    )
                    RegionGuiClient.request()
                    minecraft?.gui?.setScreen(RegionListScreen())
                }
            }.bounds(center - 100, fieldY + 44, 98, 20).build(),
        )

        addRenderableWidget(
            Button.builder(Component.translatable("worldguard.gui.button.cancel")) {
                minecraft?.gui?.setScreen(RegionListScreen())
            }.bounds(center + 2, fieldY + 44, 98, 20).build(),
        )
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        val center = width / 2
        val fieldY = height / 2 - 34
        graphics.text(font, title, center - font.width(title) / 2, fieldY - 24, 0xFFFFFFFF.toInt())
        graphics.text(
            font,
            Component.translatable("worldguard.gui.define.hint"),
            center - 100,
            fieldY + 26,
            0xFFA0A0A0.toInt(),
        )
    }

    private companion object {
        /** 上游保留 id：不能通过 `define` 创建，改用 `/rg info` 触发按需创建。 */
        const val GLOBAL_REGION_ID = "__global__"
    }
}
