package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 瞬间效果生效前检查药水名单和喷溅标志。
 *
 * <p>瞬间治疗和瞬间伤害覆盖了这个方法，由它们自己的注入处理，不会重复进入这里。</p>
 */
@Mixin(MobEffect.class)
public class InstantaneousEffectMixin {

    /**
     * 取消被拒绝的瞬间效果。
     *
     * @param level 世界
     * @param source 直接来源
     * @param owner 主人
     * @param mob 受影响的生物
     * @param amplification 效果等级
     * @param scale 距离衰减
     * @param ci 回调
     */
    @Inject(method = "applyInstantaneousEffect", at = @At("HEAD"), cancellable = true)
    private void wgf$guardInstant(ServerLevel level, Entity source, Entity owner, LivingEntity mob,
                                  int amplification, double scale, CallbackInfo ci) {
        if (FabricWorldRules.denyPotionSplash(source) || wgf$deniesListed(mob, source, amplification)) {
            ci.cancel();
        }
    }

    @Unique
    private boolean wgf$deniesListed(LivingEntity mob, Entity source, int amplification) {
        Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder((MobEffect) (Object) this);
        boolean splashOrigin = source instanceof AbstractThrownPotion || source instanceof AreaEffectCloud;
        return FabricWorldRules.denyBlockedPotion(mob, new MobEffectInstance(holder, 1, amplification), splashOrigin);
    }
}
