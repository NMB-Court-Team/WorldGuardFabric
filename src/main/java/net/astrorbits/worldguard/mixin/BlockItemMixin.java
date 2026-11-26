package net.astrorbits.worldguard.mixin;

import net.astrorbits.worldguard.event.FabricEventRegistrar;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 方块放置拦截。
 *
 * <p>原版在 {@link BlockItem#place(BlockPlaceContext)} 里完成放置。Fabric API
 * 没有放置前事件，因此在方法开头派发放置事件。监听器拒绝时返回
 * {@link InteractionResult#FAIL}，方块不会被放下，物品也不会被消耗。
 * 同一次放置只派发这一次事件。</p>
 */
@Mixin(BlockItem.class)
public abstract class BlockItemMixin {

    /**
     * 放置前把这次操作交给已注册的放置监听器。
     *
     * @param placeContext 放置上下文
     * @param cir          返回值回调
     */
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void wgf$checkPlacement(BlockPlaceContext placeContext, CallbackInfoReturnable<InteractionResult> cir) {
        if (FabricEventRegistrar.denyBlockPlacement((BlockItem) (Object) this, placeContext)) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }
}
