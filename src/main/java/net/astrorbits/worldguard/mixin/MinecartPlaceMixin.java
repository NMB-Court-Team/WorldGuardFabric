package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 矿车物品生成矿车之前检查 {@code vehicle-place}。
 *
 * <p>拒绝时矿车不会加入世界，后面的物品消耗也不会执行。未设置不干预。</p>
 */
@Mixin(MinecartItem.class)
public class MinecartPlaceMixin {

    /**
     * 在加入世界之前取消被拒绝的矿车。
     *
     * @param context 使用上下文
     * @param cir 返回值回调
     * @param cart 即将加入世界的矿车
     */
    @Inject(method = "useOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"),
            cancellable = true)
    private void wgf$guardMinecart(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir,
                                   @Local AbstractMinecart cart) {
        if (FabricWorldRules.denyVehiclePlace(context.getLevel(), context.getPlayer(), cart.blockPosition())) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }
}
