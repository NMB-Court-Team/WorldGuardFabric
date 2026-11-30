package net.astrorbits.worldguard.clientsync;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * 瘦模组的客户端入口。
 *
 * <p>已经加载 {@code worldguardfabric} 时不注册接收器，避免和完整模组抢同一个包类型。</p>
 */
public final class ClientSyncClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        if (FabricLoader.getInstance().isModLoaded("worldguardfabric")) {
            return;
        }
        SectionFreezeClient.register();
    }
}
