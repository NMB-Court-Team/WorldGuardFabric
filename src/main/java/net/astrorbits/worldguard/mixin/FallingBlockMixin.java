package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 下落方块的重力。
 *
 * <p>{@code /halt-activity} 暂停期间，沙砾、沙子和红沙留在原地，并向该世界里的玩家显示边界粒子。
 * 暂停关掉后，{@code physics.no-physics-gravel} 为 {@code true} 时沙砾不下落，
 * {@code physics.no-physics-sand} 为 {@code true} 时沙子和红沙不下落。
 * 这两项先于区域开关。全部下落方块再看 {@code block-gravity} 的有效值。</p>
 */
@Mixin(FallingBlock.class)
public abstract class FallingBlockMixin {

    /**
     * 暂停期间，或对应的重力配置为 {@code true} 时，不生成下落实体。
     *
     * @param state 方块状态
     * @param level 世界
     * @param pos 方块位置
     * @param random 随机源，这里不使用
     * @param ci 回调信息
     */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void wgf$keepInPlace(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (FabricWorldRules.denyFalling(level, pos, state)) {
            ci.cancel();
        }
    }
}
