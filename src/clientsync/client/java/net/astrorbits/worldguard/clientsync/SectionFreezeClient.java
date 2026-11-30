package net.astrorbits.worldguard.clientsync;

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
     */
    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SectionFreezePayload.TYPE, (payload, context) ->
                ClientFreezeMask.replace(payload));
    }
}
