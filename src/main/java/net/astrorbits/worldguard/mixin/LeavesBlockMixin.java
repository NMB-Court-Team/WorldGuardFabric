package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截树叶的自然凋零。
 */
@Mixin(LeavesBlock.class)
public abstract class LeavesBlockMixin {

    /**
     * 在树叶随刻凋零前检查区域规则。
     *
     * @param state 方块状态
     * @param level 世界
     * @param pos 树叶位置
     * @param random 随机源
     * @param ci 回调信息
     */
    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void wgf$denyLeafDecay(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (FabricWorldRules.denyLeafDecay(level, pos)) {
            ci.cancel();
        }
    }
}
