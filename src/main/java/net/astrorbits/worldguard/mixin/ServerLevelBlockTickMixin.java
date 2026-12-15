package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.protection.flags.Flags;
import net.astrorbits.worldguard.dynamics.BlockUpdateRules;
import net.astrorbits.worldguard.dynamics.RandomTickLeaves;
import net.astrorbits.worldguard.dynamics.SectionUpdateCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SpeleothemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 计划刻、流体刻、方块事件和随机刻。
 *
 * <p>计划刻默认看 {@code block-update}。下落方块和滴水石的计划刻改看 {@code block-gravity}。
 * 流体刻里水和流水看 {@code water-flow}，岩浆和流动岩浆看 {@code lava-flow}。
 * 方块事件里只有活塞看 {@code pistons}，其它方块的方块事件照常执行。
 * 随机刻能对应到叶子的看叶子，其余看 {@code random-ticks}。</p>
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelBlockTickMixin {

    /**
     * 计划刻被对应开关拒绝时不执行。
     *
     * @param pos 方块坐标
     * @param type 预约这次刻的方块
     * @param ci 回调信息
     */
    @Inject(method = "tickBlock", at = @At("HEAD"), cancellable = true)
    private void wgf$tickBlock(BlockPos pos, Block type, CallbackInfo ci) {
        boolean gravity = type instanceof FallingBlock || type instanceof SpeleothemBlock;
        if (SectionUpdateCache.denies((ServerLevel) (Object) this, pos, gravity ? Flags.BLOCK_GRAVITY : Flags.BLOCK_UPDATE)) {
            ci.cancel();
        }
    }

    /**
     * 水和岩浆的计划刻被对应流动开关拒绝时不执行。
     *
     * @param pos 流体坐标
     * @param type 预约这次刻的流体
     * @param ci 回调信息
     */
    @Inject(method = "tickFluid", at = @At("HEAD"), cancellable = true)
    private void wgf$tickFluid(BlockPos pos, Fluid type, CallbackInfo ci) {
        if (type == null) {
            return;
        }
        boolean lava = type == Fluids.LAVA || type == Fluids.FLOWING_LAVA;
        boolean water = type == Fluids.WATER || type == Fluids.FLOWING_WATER;
        if (!lava && !water) {
            return;
        }
        if (SectionUpdateCache.denies((ServerLevel) (Object) this, pos, lava ? Flags.LAVA_FLOW : Flags.WATER_FLOW)) {
            ci.cancel();
        }
    }

    /**
     * 活塞的方块事件在 {@code pistons} 有效拒绝时不触发，调用方因此也不会向客户端广播。
     *
     * <p>其它方块的方块事件不看 {@code block-update}。发出事件的一方在发出前已经改好了自己的状态，
     * 事件负责把剩下的部分做完，例如钟在事件里登记这次敲击，方块实体之后的每一刻都依赖这份登记。
     * 拦掉事件会让这类方块停在一次只改了一半的状态上。</p>
     *
     * @param eventData 事件的位置、方块和两个参数
     * @param cir 返回值回调。拒绝时写成 {@code false}
     */
    @Inject(method = "doBlockEvent", at = @At("HEAD"), cancellable = true)
    private void wgf$blockEvent(BlockEventData eventData, CallbackInfoReturnable<Boolean> cir) {
        if (eventData == null || !BlockUpdateRules.isPiston(eventData.block())) {
            return;
        }
        if (SectionUpdateCache.denies((ServerLevel) (Object) this, eventData.pos(), Flags.PISTONS)) {
            cir.setReturnValue(false);
        }
    }

    /**
     * 方块随机刻按叶子或 {@code random-ticks} 取消。
     *
     * @param state 方块状态
     * @param level 世界
     * @param pos 方块坐标
     * @param random 随机源
     * @param original 原版随机刻
     */
    @WrapOperation(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void wgf$blockRandomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random,
                                     Operation<Void> original) {
        if (RandomTickLeaves.cancelBlock(level, pos, state)) {
            return;
        }
        original.call(state, level, pos, random);
    }

    /**
     * 流体随机刻按 {@code lava-fire} 或 {@code random-ticks} 取消。
     *
     * @param fluid 流体状态
     * @param level 世界
     * @param pos 流体坐标
     * @param random 随机源
     * @param original 原版随机刻
     */
    @WrapOperation(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/material/FluidState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void wgf$fluidRandomTick(FluidState fluid, ServerLevel level, BlockPos pos, RandomSource random,
                                     Operation<Void> original) {
        if (RandomTickLeaves.cancelFluid(level, pos, fluid)) {
            return;
        }
        original.call(fluid, level, pos, random);
    }
}
