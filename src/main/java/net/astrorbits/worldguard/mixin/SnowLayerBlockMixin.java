package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 为积雪融化接入区域 flag {@code snow-melt} 与世界配置 {@code dynamics.disable-snow-melting}。
 *
 * <p>雪层的随机刻只负责融化，取消整个随机刻即可。</p>
 */
@Mixin(SnowLayerBlock.class)
public class SnowLayerBlockMixin {

    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void wgf$checkMelt(BlockState state, ServerLevel level, BlockPos pos,
                               RandomSource random, CallbackInfo ci) {
        if (FabricWorldRules.denySnowMelt(level, pos)) {
            ci.cancel();
        }
    }
}
