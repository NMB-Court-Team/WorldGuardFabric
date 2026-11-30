package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.protection.flags.Flags;
import net.astrorbits.worldguard.dynamics.SectionUpdateCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SpeleothemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 滴水石失去支撑后的下落。
 *
 * <p>{@code block-gravity} 有效拒绝时不预约下落计划刻，计划刻里也不生成下落实体。
 * 生长和滴水走随机刻叶子，不经过这里。水流的流体计划刻使用另一个重载，不会被包住。
 * 预约发生在地形生成里时，{@code ticks} 不是 {@link ServerLevel}，仍按原版预约。</p>
 */
@Mixin(SpeleothemBlock.class)
public abstract class SpeleothemFallMixin {

    /**
     * 重力被拒绝时不预约滴水石自己的下落刻。
     *
     * @param ticks 计划刻入口
     * @param pos 滴水石坐标
     * @param type 要预约的方块
     * @param tickDelay 延迟的游戏刻
     * @param original 原版预约
     */
    @WrapOperation(method = "updateShape", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/ScheduledTickAccess;scheduleTick(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Block;I)V"))
    private void wgf$scheduleFall(ScheduledTickAccess ticks, BlockPos pos, Block type, int tickDelay, Operation<Void> original) {
        if (ticks instanceof ServerLevel level && SectionUpdateCache.denies(level, pos, Flags.BLOCK_GRAVITY)) {
            return;
        }
        original.call(ticks, pos, type, tickDelay);
    }

    /**
     * 重力被拒绝时不把滴水石变成下落实体。
     *
     * @param state 滴水石状态
     * @param level 世界
     * @param pos 滴水石坐标
     * @param random 随机源，这里不使用
     * @param ci 回调信息
     */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void wgf$noFall(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (SectionUpdateCache.denies(level, pos, Flags.BLOCK_GRAVITY)) {
            ci.cancel();
        }
    }
}
