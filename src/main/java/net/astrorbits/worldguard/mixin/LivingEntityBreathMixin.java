package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 雕刻南瓜在水下提供呼吸。
 *
 * <p>只改玩家。{@code default.pumpkin-scuba} 为 {@code true} 且头盔是雕刻南瓜时，
 * {@code canBreatheUnderwater} 返回 {@code true}，氧气不再下降。
 * 配置为 {@code false} 时不改原版溺水。</p>
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityBreathMixin {

    /**
     * 满足南瓜头条件时直接视为可以在水下呼吸。
     *
     * @param cir 返回值回调
     */
    @Inject(method = "canBreatheUnderwater", at = @At("HEAD"), cancellable = true)
    private void wgf$pumpkinScuba(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer player && FabricWorldRules.pumpkinScuba(player)) {
            cir.setReturnValue(true);
        }
    }
}
