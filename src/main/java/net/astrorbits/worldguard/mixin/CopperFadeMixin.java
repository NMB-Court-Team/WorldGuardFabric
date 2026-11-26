package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.ChangeOverTimeBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 铜块随时间氧化前检查 {@code copper-fade}。
 *
 * <p>{@code dynamics.disable-copper-block-fade} 为 {@code true} 时不氧化，与区域开关无关。
 * 雷击清理铜锈不经过这里。</p>
 */
@Mixin(ChangeOverTimeBlock.class)
public interface CopperFadeMixin {

    /**
     * 拒绝时这次不氧化。
     *
     * @param state 当前方块
     * @param level 世界
     * @param pos 铜块位置
     * @param random 随机源
     * @param ci 回调信息
     */
    @Inject(method = "changeOverTime", at = @At("HEAD"), cancellable = true)
    private void wgf$guardFade(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (FabricWorldRules.denyCopperFade(level, pos)) {
            ci.cancel();
        }
    }
}
