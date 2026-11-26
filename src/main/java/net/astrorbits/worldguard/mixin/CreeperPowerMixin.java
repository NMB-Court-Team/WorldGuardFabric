package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * {@code weather.disable-powered-creepers} 为 {@code true} 时，苦力怕被雷劈后不进入高压状态。
 *
 * <p>雷击伤害仍由原版先结算。与区域开关无关。</p>
 */
@Mixin(Creeper.class)
public class CreeperPowerMixin {

    /**
     * 配置要求时不写入高压标记。
     *
     * @param data 实体同步数据
     * @param accessor 被写入的字段
     * @param value 原版要写入的值
     * @param original 原始写入
     */
    @WrapOperation(method = "thunderHit", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/syncher/SynchedEntityData;set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;)V"))
    private void wgf$guardPower(SynchedEntityData data, EntityDataAccessor<?> accessor, Object value, Operation<Void> original) {
        Creeper self = (Creeper) (Object) this;
        if (self.level() instanceof ServerLevel level && FabricWorldRules.denyCreeperPower(level)) {
            return;
        }
        original.call(data, accessor, value);
    }
}
