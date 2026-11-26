package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 每刻检查玩家背包和末影箱里的无限堆叠。
 *
 * <p>{@code protection.remove-infinite-stacks} 为 {@code false} 时什么都不做。
 * 为 {@code true} 时，只把数量大于最大堆叠的物品从背包和末影箱换成空物品。</p>
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerInfiniteMixin {

    /**
     * 在玩家刻开始时清掉无限堆叠。
     *
     * @param ci 回调信息
     */
    @Inject(method = "tick", at = @At("HEAD"))
    private void wgf$clearInfinite(CallbackInfo ci) {
        FabricWorldRules.clearInfiniteStacks((ServerPlayer) (Object) this);
    }
}
