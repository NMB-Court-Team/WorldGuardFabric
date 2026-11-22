package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 为经验球接入区域 flag {@code exp-drops}。
 *
 * <p>取消 {@code playerTouch} 即可阻止经验被拾取，等价于上游把
 * {@code PlayerPickupExperienceEvent} 标记为取消。</p>
 */
@Mixin(ExperienceOrb.class)
public class ExperienceOrbPickupMixin {

    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void wgf$checkPickup(Player player, CallbackInfo ci) {
        ExperienceOrb self = (ExperienceOrb) (Object) this;
        if (self.level() instanceof ServerLevel level
                && FabricWorldRules.denyExpPickup(level, player, self.blockPosition())) {
            ci.cancel();
        }
    }
}
