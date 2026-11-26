package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 在快捷栏物品离开背包之前检查 {@code item-drop}。
 *
 * <p>{@code ServerPlayer#drop(boolean)} 会先从选中格取出物品，再调用三参数的
 * {@code drop}。拒绝时在取出之前取消，物品留在选中格。创造模式的丢弃键也走这个方法。
 * 客户端发出丢弃时已经先改了自己的数量，因此取消后要把当前容器内容发回客户端，
 * 界面数量才和背包里剩下的数量一致。</p>
 */
@Mixin(ServerPlayer.class)
public class ServerPlayerDropMixin {

    /**
     * 区域拒绝丢弃时不取出快捷栏物品，并把背包内容发回客户端。
     *
     * @param all 是否丢出整组
     * @param ci 回调
     */
    @Inject(method = "drop(Z)V", at = @At("HEAD"), cancellable = true)
    private void wgf$guardHotbarDrop(boolean all, CallbackInfo ci) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (self.level() instanceof ServerLevel level && FabricWorldRules.denyItemDrop(level, self)) {
            self.containerMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }
}
