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
 * 创建结构解析器之前做区域判定：只要有任意一个目标位置被拒绝，就让整个移动失败（返回
 * {@code false}），不会出现半推半不推的中间状态。</p>
 *
 * <p>注入点放在解析器构造之前，而不是方法开头：收回时原版会先移除活塞头，解析器
 * 才能从活塞前方第二格正常解析；若在方法开头检查，解析器会撞上活塞头而解析失败，
 * 从而跳过全部 flag 检查。</p>
 */
@Mixin(PistonBaseBlock.class)
public abstract class PistonBaseBlockMixin {

    /**
     * 创建结构解析器前检查区域权限。
     *
     * @param level     世界
     * @param pistonPos 活塞底座坐标
     * @param direction 活塞朝向
     * @param extending 是否伸出
     * @param cir       返回值回调
     */
    @Inject(method = "moveBlocks", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/piston/PistonStructureResolver;<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Z)V",
        shift = At.Shift.BEFORE), cancellable = true)
    private void wgf$checkPistonMove(Level level, BlockPos pistonPos, Direction direction, boolean extending,
                                     CallbackInfoReturnable<Boolean> cir) {
        if (FabricProtectionChecks.denyPistonMove(level, pistonPos, direction, extending)) {
            cir.setReturnValue(false);
        }
    }
}
