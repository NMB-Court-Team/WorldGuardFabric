package net.astrorbits.worldguard.client.gui

import net.astrorbits.worldguard.client.RegionGuiClient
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
 * 区域列表界面：左侧（此处为整宽）是原版 `ObjectSelectionList` 风格的列表，
 * 顶部搜索框，底部是操作按钮。
 *
 * 所有操作都通过 `sendCommand` 以玩家身份执行 `/rg …`，权限最终由服务端判定；
 * 这里只负责把按钮状态下发成命令，并在执行后重新请求一次列表。
 */
class RegionListScreen : Screen(Component.translatable("worldguard.gui.title")) {
    private var list: RegionSelectionList? = null
    private var search: EditBox? = null
    private var data: RegionListS2C? = null
    private var refreshTicks = -1

    private var defineButton: Button? = null
    private var editButton: Button? = null
    private var deleteButton: Button? = null
    private var teleportButton: Button? = null

    override fun init() {
        data = RegionGuiClient.data
        val listTop = 48
        val listHeight = (height - listTop - 66).coerceAtLeast(40)

        val widget = RegionSelectionList(width, listHeight, listTop) { entry -> updateButtons(entry) }
        list = widget
        addRenderableWidget(widget)

        search = EditBox(font, width / 2 - 150, 22, 300, 20, Component.translatable("worldguard.gui.search"))
        search?.setResponder { filter(it) }
        search?.setHint(Component.translatable("worldguard.gui.search"))
        search?.let { addRenderableWidget(it) }

        val center = width / 2
        val totalWidth = 300
        val gap = 2
        val buttonWidth = (totalWidth - gap * 4) / 5
        var x = center - totalWidth / 2
        val y = height - 56

        defineButton = button(Component.translatable("worldguard.gui.button.define"), x, y, buttonWidth) {
            minecraft?.gui?.setScreen(DefineRegionScreen())
        }
        x += buttonWidth + gap
        editButton = button(Component.translatable("worldguard.gui.button.edit"), x, y, buttonWidth) {
            selected()?.let { minecraft?.gui?.setScreen(RegionSettingsScreen(it, data)) }
        }
        x += buttonWidth + gap
        deleteButton = button(Component.translatable("worldguard.gui.button.delete"), x, y, buttonWidth) {
            selected()?.let {
                sendCommand("rg remove ${it.id}")
                scheduleRefresh()
            }
        }
        x += buttonWidth + gap
        teleportButton = button(Component.translatable("worldguard.gui.button.teleport"), x, y, buttonWidth) {
            selected()?.let {
                sendCommand("rg teleport ${it.id}")
                scheduleRefresh()
            }
        }
        x += buttonWidth + gap
        button(Component.translatable("worldguard.gui.button.done"), x, y, buttonWidth) { onClose() }

        populate()
    }

    /** 收到服务端回包时刷新列表；界面已关闭则忽略。 */
    fun onDataReceived(payload: RegionListS2C) {
        data = payload
        populate()
    }

    override fun tick() {
        super.tick()
        if (refreshTicks > 0) {
            refreshTicks--
            if (refreshTicks == 0) {
                RegionGuiClient.request()
            }
        }
    }

    private fun scheduleRefresh() {
        refreshTicks = 20
    }

    private fun populate() {
        val widget = list ?: return
        val payload = data
        widget.replace(payload?.regions.orEmpty())
        widget.setScrollAmount(0.0)
        if (payload?.ready == false) {
            widget.setSelected(null)
        }
        widget.selectFirst()
        updateButtons(widget.selected)
    }

    private fun filter(text: String) {
        val widget = list ?: return
        val all = data?.regions.orEmpty()
        val needle = text.trim().lowercase()
        widget.replace(if (needle.isEmpty()) all else all.filter { it.id.lowercase().contains(needle) })
        widget.selectFirst()
        updateButtons(widget.selected)
    }

    private fun selected(): RegionView? = list?.selected?.region

    private fun updateButtons(entry: RegionSelectionList.RegionEntry?) {
        val hasSelection = entry != null
        defineButton?.active = data?.canDefine == true
        editButton?.active = hasSelection
        deleteButton?.active = hasSelection && entry.region.managed
        teleportButton?.active = hasSelection
    }

    private fun button(
        label: Component,
        x: Int,
        y: Int,
        width: Int,
        action: () -> Unit,
    ): Button = addRenderableWidget(Button.builder(label) { action() }.bounds(x, y, width, 20).build())

    private fun sendCommand(command: String) {
        minecraft?.player?.connection?.sendCommand(command)
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        graphics.text(font, title, width / 2 - font.width(title) / 2, 12, 0xFFFFFFFF.toInt())

        val payload = data
        if (payload == null) {
            graphics.text(
                font,
                Component.translatable("worldguard.gui.state.loading"),
                width / 2 - 40,
                height / 2,
                0xFFA0A0A0.toInt(),
            )
            return
        }
        if (!payload.ready) {
            graphics.text(
                font,
                Component.translatable("worldguard.gui.state.not_ready"),
                width / 2 - 80,
                height / 2 - 10,
                0xFFFFAA00.toInt(),
            )
            return
        }
        if (payload.regions.isEmpty()) {
            graphics.text(
                font,
                Component.translatable("worldguard.gui.region.list.empty"),
                width / 2 - 80,
                height / 2 - 10,
                0xFFA0A0A0.toInt(),
            )
        }
    }

    /** `ObjectSelectionList` 的薄包装：对外暴露替换与选中访问。 */
    private class RegionSelectionList(
        width: Int,
        height: Int,
        y: Int,
        private val onSelectionChanged: (RegionEntry?) -> Unit,
    ) : ObjectSelectionList<RegionSelectionList.RegionEntry>(Minecraft.getInstance(), width, height, y, 24) {
        override fun getRowWidth(): Int = 300

        override fun setSelected(selected: RegionEntry?) {
            super.setSelected(selected)
            onSelectionChanged(selected)
        }

        fun replace(regions: List<RegionView>) {
            replaceEntries(regions.map { RegionEntry(it) })
        }

        /** 选中第一项，让按钮立刻可用（原版世界列表不自动选，这里为了少点一次）。 */
        fun selectFirst() {
            if (selected == null) {
                children().firstOrNull()?.let { setSelected(it) }
            }
        }

        class RegionEntry(val region: RegionView) : Entry<RegionEntry>() {
            override fun extractContent(
                graphics: GuiGraphicsExtractor,
                mouseX: Int,
                mouseY: Int,
                hovered: Boolean,
                partialTick: Float,
            ) {
                val font = Minecraft.getInstance().font
                graphics.fill(
                    contentX - 2,
                    contentY - 2,
                    contentX + contentWidth + 2,
                    contentY + contentHeight,
                    0x66000000,
                )
                graphics.text(font, Component.literal(region.id), contentX, contentY + 3, 0xFFFFFFFF.toInt())
                val info = Component.literal("${region.type}  P${region.priority}")
                graphics.text(
                    font,
                    info,
                    contentX + contentWidth - font.width(info),
                    contentY + 3,
                    0xFFA0A0A0.toInt(),
                )
            }

            override fun getNarration(): Component = Component.literal(region.id)
        }
    }
}
