package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 为作物生长接入区域 flag {@code crop-growth} 与世界配置 {@code dynamics.disable-crop-growth}。
 *
 * <p>取消随机刻即可让作物停在当前阶段；骨粉路径不受影响，与上游一致。</p>
 */
@Mixin(CropBlock.class)
public class CropBlockMixin {

    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void wgf$checkGrowth(BlockState state, ServerLevel level, BlockPos pos,
                                 RandomSource random, CallbackInfo ci) {
        if (FabricWorldRules.denyCropGrowth(level, pos)) {
            ci.cancel();
        }
    }
}
