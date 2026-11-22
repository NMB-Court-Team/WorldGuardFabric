package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截岩浆点燃周围方块。
 */
@Mixin(LavaFluid.class)
public abstract class LavaFluidMixin {

    /**
     * 在岩浆随刻点燃前检查区域规则。
     *
     * @param level 世界
     * @param pos 岩浆位置
     * @param fluidState 流体状态
     * @param random 随机源
     * @param ci 回调信息
     */
    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void wgf$denyLavaFire(ServerLevel level, BlockPos pos, FluidState fluidState, RandomSource random, CallbackInfo ci) {
        if (FabricWorldRules.denyLavaFire(level, pos)) {
            ci.cancel();
        }
    }
}
