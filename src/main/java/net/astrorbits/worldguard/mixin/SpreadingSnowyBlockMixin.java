package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SpreadingSnowyBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截草方块与菌丝的随机刻。
 *
 * <p>菌丝看 {@code mycelium-spread} 和 {@code dynamics.disable-mycelium-spread}。
 * 其他会蔓延的方块看 {@code grass-growth} 和 {@code dynamics.disable-grass-growth}。
 * 拒绝时取消整次随机刻：既不向周围蔓延，也不能存活时也不会退化成泥土。</p>
 */
@Mixin(SpreadingSnowyBlock.class)
public abstract class SpreadingSnowyBlockMixin {

    /**
     * 在随机刻开始时按方块种类检查。拒绝则整次随机刻不跑。
     *
     * @param state 方块状态
     * @param level 世界
     * @param pos 方块位置
     * @param random 随机源
     * @param ci 回调信息
     */
    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void wgf$denySpread(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (state.is(Blocks.MYCELIUM)) {
            if (FabricWorldRules.denyMyceliumSpread(level, pos)) {
                ci.cancel();
            }
            return;
        }
        if (FabricWorldRules.denyGrassGrowth(level, pos)) {
            ci.cancel();
        }
    }
}
