package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 末影珍珠命中后、传送主人之前检查 {@code enderpearl}。
 *
 * <p>投掷者脚下或落点为拒绝时丢弃珍珠并且不传送。默认允许。</p>
 */
@Mixin(ThrownEnderpearl.class)
public class ThrownEnderpearlMixin {

    /**
     * 拒绝时不再执行命中后的传送。
     *
     * @param hitResult 命中结果
     * @param ci 回调
     */
    @Inject(method = "onHit", at = @At("HEAD"), cancellable = true)
    private void wgf$guardPearl(HitResult hitResult, CallbackInfo ci) {
        ThrownEnderpearl self = (ThrownEnderpearl) (Object) this;
        if (self.level().isClientSide()) {
            return;
        }
        if (FabricWorldRules.denyEnderPearl(self.getOwner(), self.blockPosition())) {
            self.discard();
            ci.cancel();
        }
    }
}
