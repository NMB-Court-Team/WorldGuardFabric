package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.protection.flags.Flags;
import net.astrorbits.worldguard.dynamics.SectionUpdateCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SpeleothemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 方块被写进区块之后，按该格的 {@code block-update} 决定要不要通知邻居。
 *
 * <p>方块状态本身已经写入。这里跳过的是移除后的邻居通知，以及新方块的 {@code onPlace}。
 * 下落方块和滴水石在 {@code block-gravity} 有效允许时仍会执行 {@code onPlace}，以便预约下落。
 * 不是服务端世界时不拦截。</p>
 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkBlockUpdateMixin {

    /**
     * {@code block-update} 有效拒绝时不通知被拆掉的方块的邻居。
     *
     * @param state 被拆掉的方块
     * @param level 世界
     * @param pos 方块坐标
     * @param movedByPiston 是否由活塞移动引起
     * @param original 原版调用
     */
    @WrapOperation(method = "setBlockState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;affectNeighborsAfterRemoval(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Z)V"))
    private void wgf$skipRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston,
                                 Operation<Void> original) {
        if (SectionUpdateCache.denies(level, pos, Flags.BLOCK_UPDATE)) {
            return;
        }
        original.call(state, level, pos, movedByPiston);
    }

    /**
     * {@code block-update} 有效拒绝时不跑 {@code onPlace}。重力仍允许时下落方块和滴水石例外。
     *
     * @param state 新方块
     * @param level 世界
     * @param pos 方块坐标
     * @param oldState 原来的方块
     * @param movedByPiston 是否由活塞移动引起
     * @param original 原版调用
     */
    @WrapOperation(method = "setBlockState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;onPlace(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)V"))
    private void wgf$skipOnPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston,
                                 Operation<Void> original) {
        if (skipOnPlace(level, pos, state)) {
            return;
        }
        original.call(state, level, pos, oldState, movedByPiston);
    }

    private static boolean skipOnPlace(Level level, BlockPos pos, BlockState state) {
        if (!SectionUpdateCache.denies(level, pos, Flags.BLOCK_UPDATE)) {
            return false;
        }
        if ((state.getBlock() instanceof FallingBlock || state.getBlock() instanceof SpeleothemBlock)
                && !SectionUpdateCache.denies(level, pos, Flags.BLOCK_GRAVITY)) {
            return false;
        }
        return true;
    }
}
