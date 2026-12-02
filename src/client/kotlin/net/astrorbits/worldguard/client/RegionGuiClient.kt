package net.astrorbits.worldguard.client

import net.astrorbits.worldguard.network.RegionListRequestC2S
import net.astrorbits.worldguard.network.RegionListS2C
import net.astrorbits.worldguard.client.gui.RegionDataListener
import net.astrorbits.worldguard.client.gui.RegionListScreen
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking

/**
 * 客户端 GUI 的入口：注册 `/wggui` 命令与区域列表回包接收器。
 *
 * 数据只保存在内存里（[data]），切换维度后会自动重新请求；重连后需要重新打开界面（本类不处理连接事件）；
 * 这里不做任何本地持久化，也不缓存到磁盘。
 */
object RegionGuiClient {
    /** 最近一次服务端下发的快照；为 null 表示还没收到回包。 */
    @Volatile
    var data: RegionListS2C? = null
        private set

    /** 打开界面时记录的维度，用于发现玩家切换维度后自动刷新。 */
    private var requestedDimension: String? = null

    /**
     * 待打开界面的剩余 tick 数。
     *
     * `/wggui` 在聊天界面里执行，命令返回后聊天界面才会关闭；若此时立刻切换界面，会被随后的关闭覆盖，
     * 表现为命令没有任何效果。因此先在这里排队，等聊天界面消失后再打开。
     */
    private var pendingOpenTicks = 0

    /** 在客户端初始化阶段调用一次。 */
    fun init() {
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            if (pendingOpenTicks > 0) {
                if (client.gui.screen() == null) {
                    pendingOpenTicks = 0
                    open(client)
                } else {
                    pendingOpenTicks--
                }
            }
            val player = client.player ?: return@register
            // 没开过界面就不需要跟维度，省掉每 tick 一次维度 id 字符串。
            val previous = requestedDimension ?: return@register
            val dimension = player.level().dimension().identifier().toString()
            if (previous != dimension) {
                requestedDimension = dimension
                request()
            }
        }

        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                ClientCommands.literal("wggui").executes {
                    pendingOpenTicks = 5
                    1
                },
            )
        }

        ClientPlayNetworking.registerGlobalReceiver(RegionListS2C.TYPE) { payload, context ->
            context.client().execute {
                data = payload
                (context.client().gui.screen() as? RegionDataListener)?.onRegionData(payload)
            }
        }
    }

    /** 向服务端请求当前维度的区域列表。 */
    fun request() {
        if (ClientPlayNetworking.canSend(RegionListRequestC2S.TYPE)) {
            ClientPlayNetworking.send(RegionListRequestC2S.of(""))
        }
    }

    /** 打开区域列表界面，并立即发出一次请求。 */
    fun open(client: net.minecraft.client.Minecraft) {
        requestedDimension = client.player?.level()?.dimension()?.identifier()?.toString()
        request()
        client.gui.setScreen(RegionListScreen())
    }
}
