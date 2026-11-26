package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 喷溅药水命中后施加持续效果之前检查药水限制。
 *
 * <p>{@code potion-splash} 为拒绝时，整次效果施加都不执行。名单内的效果在喷溅来源上
 * 不能用 {@code worldguard.override.potions} 绕过
 * {@code gameplay.block-potions-overly-reliably}。瞬时效果由效果基类上的注入处理。</p>
 */
@Mixin(ThrownSplashPotion.class)
public class ThrownSplashPotionMixin {

    /**
     * 落点拒绝喷溅时不施加任何药水效果。
     *
     * @param level 世界
     * @param potionItem 药水物品
     * @param hitResult 命中结果
     * @param ci 回调
     */
    @Inject(method = "onHitAsPotion", at = @At("HEAD"), cancellable = true)
    private void wgf$guardSplash(ServerLevel level, ItemStack potionItem, HitResult hitResult, CallbackInfo ci) {
        ThrownSplashPotion self = (ThrownSplashPotion) (Object) this;
        if (FabricWorldRules.denyPotionSplash(self)) {
            ci.cancel();
        }
    }

    /**
     * 跳过名单中的持续效果。喷溅来源计入可靠拦截。
     *
     * @param entity 将要获得效果的生物
     * @param effect 持续效果
     * @param source 原版传入的效果来源
     * @param original 原始调用
     * @return 是否实际加上了效果
     */
    @WrapOperation(method = "onHitAsPotion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean wgf$filterSplashEffect(LivingEntity entity, MobEffectInstance effect, Entity source,
                                           Operation<Boolean> original) {
        if (FabricWorldRules.denyBlockedPotion(entity, effect, true)) {
            return false;
        }
        return original.call(entity, effect, source);
    }
}
