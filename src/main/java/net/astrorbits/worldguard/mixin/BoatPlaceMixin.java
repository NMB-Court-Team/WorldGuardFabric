package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 船物品生成船之前检查 {@code vehicle-place}。
 *
 * <p>拒绝时船不会加入世界，物品也不会被消耗。未设置不干预。</p>
 */
@Mixin(BoatItem.class)
public class BoatPlaceMixin {

    /**
     * 在加入世界之前取消被拒绝的船。
     *
     * @param level 世界
     * @param player 使用者
     * @param hand 使用的手
     * @param boat 即将加入世界的船
     * @param cir 返回值回调
     */
    @Inject(method = "use", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"),
            cancellable = true)
    private void wgf$guardBoat(Level level, Player player, InteractionHand hand,
                               CallbackInfoReturnable<InteractionResult> cir,
                               @Local AbstractBoat boat) {
        if (FabricWorldRules.denyVehiclePlace(level, player, boat.blockPosition())) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }
}
