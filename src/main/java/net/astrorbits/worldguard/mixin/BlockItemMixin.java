package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.FabricProtectionChecks;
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
 * <p>原版在 {@link BlockItem#place(BlockPlaceContext)} 里完成「能不能放、放哪里、
 * 放上去之后做什么」，而 Fabric API 没有提供放置前事件，因此这里在方法开头插入
 * 区域判定：被拒绝时直接返回 {@link InteractionResult#FAIL}，方块不会被放置，也
 * 不会消耗物品。</p>
 */
@Mixin(BlockItem.class)
public abstract class BlockItemMixin {

    /**
     * 放置前检查区域权限。
     *
     * @param placeContext 放置上下文
     * @param cir          返回值回调
     */
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void wgf$checkPlacement(BlockPlaceContext placeContext, CallbackInfoReturnable<InteractionResult> cir) {
        if (FabricProtectionChecks.denyBlockPlace(placeContext.getLevel(), placeContext.getClickedPos(), placeContext.getPlayer())) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }
}
