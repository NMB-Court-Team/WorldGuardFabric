package net.astrorbits.worldguard.clientsync;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * 瘦模组的 Mixin 插件。
 *
 * <p>客户端已经加载 {@code worldguardfabric} 时，本配置里的 Mixin 全部不应用。
 * 冻结段的客户端拦截改由完整模组的客户端 Mixin 负责，避免同一目标被挂两次。</p>
 */
public final class ClientSyncMixinPlugin implements IMixinConfigPlugin {

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    /**
     * 完整模组不在时才应用瘦模组的 Mixin。
     *
     * @param targetClassName 目标类名
     * @param mixinClassName 本配置里的 Mixin 类名
     * @return 可以应用时返回 {@code true}
     */
    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return !FabricLoader.getInstance().isModLoaded("worldguardfabric");
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
