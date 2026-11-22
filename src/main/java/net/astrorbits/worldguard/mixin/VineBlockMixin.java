package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 为藤蔓生长接入区域 flag {@code vine-growth} 与世界配置 {@code dynamics.disable-vine-growth}。
 */
@Mixin(VineBlock.class)
public class VineBlockMixin {

    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void wgf$checkGrowth(BlockState state, ServerLevel level, BlockPos pos,
                                 RandomSource random, CallbackInfo ci) {
        if (FabricWorldRules.denyVineGrowth(level, pos)) {
            ci.cancel();
        }
    }
}
