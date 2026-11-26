package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.tags.FluidTags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截液体向相邻方块流动。
 *
 * <p>水流和岩浆流在 {@code regions.protect-against-liquid-flow} 或
 * {@code regions.high-frequency-flags} 为 {@code true} 时才查区域标志。
 * {@code fire.lava-spread-blocks} 非空时，岩浆只能流到名单中方块的上方。
 * {@code physics.disable-water-damage-blocks} 非空时，水流不冲毁名单里的方块。</p>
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

    /**
     * 白名单非空时，岩浆只能流到名单中方块的上方。
     *
     * <p>遇水变成石头的那条路径不调用这里。</p>
     *
     * @param level 世界
     * @param pos 岩浆将要流到的位置
     * @param state 目标处当前方块
     * @param direction 流动方向
     * @param target 目标处流体
     * @param ci 回调信息
     */
    @Inject(method = "spreadTo", at = @At("HEAD"), cancellable = true)
    private void wgf$denyLavaSpread(LevelAccessor level, BlockPos pos, BlockState state, Direction direction,
                                    FluidState target, CallbackInfo ci) {
        if (level instanceof Level world
                && ((FlowingFluid) (Object) this).is(FluidTags.LAVA)
                && FabricWorldRules.denyLavaSpread(world, pos)) {
            ci.cancel();
        }
    }

    /**
     * 白名单非空时，水流不冲毁名单中的方块。
     *
     * <p>空气不拦。岩浆不经过这里。</p>
     *
     * @param level 世界
     * @param pos 水将要流到的位置
     * @param state 目标处当前方块
     * @param direction 流动方向
     * @param target 目标处流体
     * @param ci 回调信息
     */
    @Inject(method = "spreadTo", at = @At("HEAD"), cancellable = true)
    private void wgf$denyWaterDamage(LevelAccessor level, BlockPos pos, BlockState state, Direction direction,
                                     FluidState target, CallbackInfo ci) {
        if (level instanceof Level world
                && ((FlowingFluid) (Object) this).is(FluidTags.WATER)
                && FabricWorldRules.denyWaterDamage(world, state)) {
            ci.cancel();
        }
    }
}
