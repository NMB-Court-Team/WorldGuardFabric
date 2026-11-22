package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截液体向相邻方块流动。
 */
@Mixin(FlowingFluid.class)
public abstract class FlowingFluidMixin {

    /**
     * 在液体扩散前检查区域规则。
     *
     * @param level 世界
     * @param pos 液体位置
     * @param state 液体所在方块状态
     * @param fluidState 流体状态
     * @param ci 回调信息
     */
    @Inject(method = "spread", at = @At("HEAD"), cancellable = true)
    private void wgf$denyLiquidFlow(ServerLevel level, BlockPos pos, BlockState state, FluidState fluidState, CallbackInfo ci) {
        boolean lava = fluidState.getType().isSame(Fluids.LAVA);
        if (FabricWorldRules.denyLiquidFlow(level, pos, lava)) {
            ci.cancel();
        }
    }
}
