package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 饥饿消耗与自然回血。
 *
 * <p>饥饿值下降仍按 {@code hunger-drain} 回退本刻内减少的饥饿值和饱食度。
 * 自然回血的两处 {@code player.heal} 在 {@code default.disable-health-regain}
 * 为 {@code true}，或区域启用且 {@code natural-health-regen} 为拒绝时不执行。
 * 绕过区域只跳过标志。吃东西加的饥饿值不经过这里。</p>
 */
@Mixin(FoodData.class)
public abstract class FoodDataHungerMixin {

    @Shadow
    private int foodLevel;

    @Shadow
    private float saturationLevel;

    @Unique
    private int wgf$foodLevelBefore;

    @Unique
    private float wgf$saturationBefore;

    /**
     * 记录本刻开始时的饥饿值。
     *
     * @param player 玩家
     * @param ci 回调信息
     */
    @Inject(method = "tick", at = @At("HEAD"))
    private void wgf$captureHunger(ServerPlayer player, CallbackInfo ci) {
        this.wgf$foodLevelBefore = this.foodLevel;
        this.wgf$saturationBefore = this.saturationLevel;
    }

    /**
     * 按区域规则回退本刻内下降的饥饿值与饱食度。
     *
     * @param player 玩家
     * @param ci 回调信息
     */
    @Inject(method = "tick", at = @At("RETURN"))
    private void wgf$restoreHunger(ServerPlayer player, CallbackInfo ci) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (!FabricWorldRules.denyHungerDrain(level, player)) {
            return;
        }
        if (this.foodLevel < this.wgf$foodLevelBefore) {
            this.foodLevel = this.wgf$foodLevelBefore;
        }
        if (this.saturationLevel < this.wgf$saturationBefore) {
            this.saturationLevel = this.wgf$saturationBefore;
        }
    }

    /**
     * 按世界配置和 {@code natural-health-regen} 决定是否执行这次治疗。
     *
     * @param player 玩家
     * @param amount 本次治疗量
     * @param original 原版治疗
     */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;heal(F)V"))
    private void wgf$guardRegen(ServerPlayer player, float amount, Operation<Void> original) {
        if (FabricWorldRules.denyHealthRegen(player)) {
            return;
        }
        original.call(player, amount);
    }
}
