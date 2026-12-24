package net.astrorbits.worldguard.mixin;

import net.astrorbits.worldguard.event.FabricEventRegistrar;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 末地水晶在自己的受伤方法里直接移除并爆炸，必须在移除前检查。 */
@Mixin(EndCrystal.class)
public abstract class EndCrystalDamageMixin {

    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void wgf$guardDamage(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
        if (FabricEventRegistrar.denyDamage((EndCrystal) (Object) this, source)) {
            cir.setReturnValue(false);
        }
    }
}
