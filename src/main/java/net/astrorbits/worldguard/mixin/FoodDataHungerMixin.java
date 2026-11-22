package net.astrorbits.worldguard.mixin;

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
 * 阻止区域里的自然饥饿消耗（回退本刻内下降的饥饿值与饱食度，不影响原版其它逻辑）。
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
}
