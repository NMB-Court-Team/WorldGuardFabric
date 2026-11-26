package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.consume_effects.TeleportRandomlyConsumeEffect;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 紫颂果的随机传送生效前检查 {@code chorus-fruit-teleport}。
 *
 * <p>其他会随机传送的食物不看这个标志。标志默认允许，只有拒绝才让这次效果返回失败。</p>
 */
@Mixin(TeleportRandomlyConsumeEffect.class)
public class ChorusFruitTeleportMixin {

    /**
     * 拒绝时不尝试随机传送。
     *
     * @param level 世界
     * @param stack 被食用的物品
     * @param user 食用者
     * @param cir 返回值回调
     */
    @Inject(method = "apply", at = @At("HEAD"), cancellable = true)
    private void wgf$guardChorus(Level level, ItemStack stack, LivingEntity user,
                                 CallbackInfoReturnable<Boolean> cir) {
        if (FabricWorldRules.denyChorusTeleport(user, stack)) {
            cir.setReturnValue(false);
        }
    }
}
