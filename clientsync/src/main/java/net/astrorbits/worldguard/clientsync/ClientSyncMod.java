package net.astrorbits.worldguard.clientsync;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * 瘦模组的通用入口。
 *
 * <p>客户端已经加载 {@code worldguardfabric} 时不注册网络包。
 * 接收器和 Mixin 分别由客户端入口和 {@link ClientSyncMixinPlugin} 跳过。</p>
 */
public final class ClientSyncMod implements ModInitializer {

    @Override
    public void onInitialize() {
        if (FabricLoader.getInstance().isModLoaded("worldguardfabric")) {
            return;
        }
        SectionFreezePayload.register();
    }
}
