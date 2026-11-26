package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截岩浆点燃周围方块，以及岩浆向下流入水时变成石头。
 *
 * <p>引火看 {@code fire.disable-lava-fire-spread} 和 {@code lava-fire}。
 * 变成石头看 {@code dynamics.disable-lava-harden} 和 {@code lava-harden}。拒绝硬化后冒烟仍会播放。</p>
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

    /**
     * 岩浆向下流入水时，拒绝则不写成石头。
     *
     * <p>冒烟仍会播放。随后的普通流动不在这次调用里。</p>
     *
     * @param level 世界
     * @param pos 将要变成石头的位置
     * @param state 将要写入的方块
     * @param flags 方块更新标志
     * @param original 原始写入
     * @return 是否实际写入
     */
    @WrapOperation(method = "spreadTo", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/LevelAccessor;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean wgf$denyStone(LevelAccessor level, BlockPos pos, BlockState state, int flags, Operation<Boolean> original) {
        if (level instanceof ServerLevel server && FabricWorldRules.denyLavaHarden(server, pos)) {
            return false;
        }
        return original.call(level, pos, state, flags);
    }
}
