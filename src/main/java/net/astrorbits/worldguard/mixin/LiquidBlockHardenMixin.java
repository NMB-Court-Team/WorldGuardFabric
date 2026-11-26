package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 岩浆方块旁边有水时，变成黑曜石或圆石之前检查 {@code dynamics.disable-lava-harden} 和 {@code lava-harden}。
 *
 * <p>蓝冰与灵魂土变成玄武岩的那次写入不在这次包装里。拒绝后岩浆保持岩浆，冒烟仍会播放。</p>
 */
@Mixin(LiquidBlock.class)
public class LiquidBlockHardenMixin {

    /**
     * 拒绝时不把岩浆写成固体。
     *
     * @param level 世界
     * @param pos 岩浆位置
     * @param state 将要写入的黑曜石或圆石
     * @param original 原始写入
     * @return 是否实际写入
     */
    @WrapOperation(method = "shouldSpreadLiquid", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",
            ordinal = 0))
    private boolean wgf$guardHarden(Level level, BlockPos pos, BlockState state, Operation<Boolean> original) {
        if (FabricWorldRules.denyLavaHarden(level, pos)) {
            return false;
        }
        return original.call(level, pos, state);
    }
}
