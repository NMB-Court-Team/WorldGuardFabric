package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.astrorbits.worldguard.event.FabricEventRegistrar;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.EquipmentDispenseItemBehavior;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 等原版选定穿戴目标，再在扣除物品前判定。 */
@Mixin(EquipmentDispenseItemBehavior.class)
public abstract class EquipmentDispenseMixin {

    @Inject(method = "dispenseEquipment", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;split(I)Lnet/minecraft/world/item/ItemStack;"),
            cancellable = true)
    private static void wgf$guardEquipment(BlockSource source, ItemStack stack, CallbackInfoReturnable<Boolean> cir,
                                            @Local LivingEntity target) {
        if (target instanceof ArmorStand stand && FabricEventRegistrar.denyArmorStandDispense(source, stand)) {
            // 返回已处理，避免原版回退到把物品弹出发射器。
            cir.setReturnValue(true);
        }
    }
}
