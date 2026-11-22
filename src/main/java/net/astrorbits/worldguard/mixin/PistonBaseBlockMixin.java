package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.FabricProtectionChecks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 活塞移动拦截。
 *
 * <p>原版在 {@link PistonBaseBlock#moveBlocks(Level, BlockPos, Direction, boolean)}
 * 里一次性完成「推动哪些方块、破坏哪些方块」，Fabric API 没有对应事件，因此这里在
 * 方法开头做区域判定：只要有任意一个目标位置被拒绝，就让整个移动失败（返回
 * {@code false}），活塞保持原状，不会出现半推半不推的中间状态。</p>
 */
@Mixin(PistonBaseBlock.class)
public abstract class PistonBaseBlockMixin {

    /**
     * 移动前检查区域权限。
     *
     * @param level     世界
     * @param pistonPos 活塞底座坐标
     * @param direction 活塞朝向
     * @param extending 是否伸出
     * @param cir       返回值回调
     */
    @Inject(method = "moveBlocks", at = @At("HEAD"), cancellable = true)
    private void wgf$checkPistonMove(Level level, BlockPos pistonPos, Direction direction, boolean extending,
                                     CallbackInfoReturnable<Boolean> cir) {
        if (FabricProtectionChecks.denyPistonMove(level, pistonPos, direction, extending)) {
            cir.setReturnValue(false);
        }
    }
}
