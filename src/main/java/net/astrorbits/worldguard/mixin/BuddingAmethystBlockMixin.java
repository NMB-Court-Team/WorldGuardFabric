package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BuddingAmethystBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 为紫水晶芽生长接入世界配置 {@code dynamics.disable-rock-growth}。
 *
 * <p>上游把紫水晶归在「岩石生长」里：全局开关 {@code dynamics.disable-rock-growth}
 * 与区域 flag {@code rock-growth} 任一为禁止都会拦下这次随机刻。</p>
 */
@Mixin(BuddingAmethystBlock.class)
public class BuddingAmethystBlockMixin {

    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void wgf$checkGrowth(BlockState state, ServerLevel level, BlockPos pos,
                                 RandomSource random, CallbackInfo ci) {
        if (FabricWorldRules.denyRockGrowth(level, pos)) {
            ci.cancel();
        }
    }
}
