package net.astrorbits.worldguard.clientsync;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * 客户端接收冻结段掩码。
 *
 * <p>必须在 {@link SectionFreezePayload#register()} 之后调用。重复调用会让 Fabric 拒绝第二次注册。</p>
 */
public final class SectionFreezeClient {

    private SectionFreezeClient() {
    }

    /**
     * 注册玩法阶段的接收器。回包在客户端线程替换 {@link ClientFreezeMask}。
     *
     * <p>网络线程只负责转发：掩码会被渲染线程的邻居更新读到，必须和它们在同一个线程上换快照。
     * 断线时清空，避免上一台服务器的冻结段留到下一次游戏。</p>
     */
    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SectionFreezePayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientFreezeMask.replace(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientFreezeMask.clear());
    }
}
