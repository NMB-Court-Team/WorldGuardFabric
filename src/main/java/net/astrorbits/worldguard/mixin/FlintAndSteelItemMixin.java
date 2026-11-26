package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 拦截打火石在受保护区域里点火。
 */
@Mixin(FlintAndSteelItem.class)
public abstract class FlintAndSteelItemMixin {

    /**
     * 点火前检查。
     *
     * <p>{@code ignition.block-lighter} 为 {@code true} 时直接失败。否则看 {@code build} 和 {@code lighter}。
     * 点击的方块和将要生成火焰的位置都要过这一关。</p>
     *
     * @param context 使用上下文
     * @param cir 返回值回调
     */
    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true)
    private void wgf$denyLighter(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        BlockPos clicked = context.getClickedPos();
        BlockPos firePos = clicked.relative(context.getClickedFace());
        // 点击的方块与将要生成的火焰位置都要检查，避免保护区域只有一层时从外侧点火。
        if (FabricWorldRules.denyLighter(context.getLevel(), clicked, context.getPlayer())
                || FabricWorldRules.denyLighter(context.getLevel(), firePos, context.getPlayer())) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }
}
