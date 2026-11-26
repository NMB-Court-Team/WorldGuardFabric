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
 * 瞬间治疗或瞬间伤害生效前检查药水名单和喷溅标志。
 *
 * <p>持续效果不经过这个方法。来源是喷溅药水或区域效果云时，名单拦截视为喷溅来源。</p>
 */
@Mixin(targets = "net.minecraft.world.effect.HealOrHarmMobEffect")
public class HealOrHarmEffectMixin {

    /**
     * 取消被拒绝的瞬间治疗或伤害。
     *
     * @param serverLevel 世界
     * @param source 直接来源
     * @param owner 主人
     * @param mob 受影响的生物
     * @param amplification 效果等级
     * @param scale 距离衰减
     * @param ci 回调
     */
    @Inject(method = "applyInstantaneousEffect", at = @At("HEAD"), cancellable = true)
    private void wgf$guardInstant(ServerLevel serverLevel, Entity source, Entity owner, LivingEntity mob,
                                  int amplification, double scale, CallbackInfo ci) {
        if (FabricWorldRules.denyPotionSplash(source) || wgf$deniesListed(mob, source, amplification)) {
            ci.cancel();
        }
    }

    /**
     * 按这个效果自己的注册项判断名单。
     *
     * @param mob 受影响的生物
     * @param source 直接来源
     * @param amplification 效果等级
     * @return 名单要求取消时返回 {@code true}
     */
    @Unique
    private boolean wgf$deniesListed(LivingEntity mob, Entity source, int amplification) {
        Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder((MobEffect) (Object) this);
        boolean splashOrigin = source instanceof AbstractThrownPotion || source instanceof AreaEffectCloud;
        return FabricWorldRules.denyBlockedPotion(mob, new MobEffectInstance(holder, 1, amplification), splashOrigin);
    }
}
