package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 生物获得持续效果之前检查药水名单和潮涌核心。
 *
 * <p>来源是喷溅药水或区域效果云时，同时检查 {@code potion-splash}。
 * 潮涌能量在 {@code gameplay.disable-conduit-effects} 为 true 时不施加。</p>
 */
@Mixin(LivingEntity.class)
public class LivingEntityEffectMixin {

    /**
     * 取消被拒绝的持续效果。
     *
     * @param newEffect 将要施加的效果
     * @param source 效果来源，可以是 {@code null}
     * @param cir 返回值回调
     */
    @Inject(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
            at = @At("HEAD"), cancellable = true)
    private void wgf$guardEffect(MobEffectInstance newEffect, Entity source, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        boolean splashOrigin = source instanceof AbstractThrownPotion || source instanceof AreaEffectCloud;
        if (FabricWorldRules.denyPotionSplash(source)
                || FabricWorldRules.denyBlockedPotion(self, newEffect, splashOrigin)) {
            cir.setReturnValue(false);
        }
    }
}
