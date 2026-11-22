package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 为地面物品接入区域 flag {@code item-pickup}。
 *
 * <p>取消 {@code playerTouch} 即可让物品留在原地，等价于上游把
 * {@code EntityPickupItemEvent} 标记为取消。</p>
 */
@Mixin(ItemEntity.class)
public class ItemEntityPickupMixin {

    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void wgf$checkPickup(Player player, CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.level() instanceof ServerLevel level
                && FabricWorldRules.denyItemPickup(level, player, self.blockPosition())) {
            ci.cancel();
        }
    }
}
