package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.protection.flags.Flags;
import net.astrorbits.worldguard.dynamics.BlockUpdateRules;
import net.astrorbits.worldguard.dynamics.SectionUpdateCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.NeighborUpdater;
import net.minecraft.world.level.redstone.Orientation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

/**
 * 在邻居更新真正执行前按接收格取消，形状更新同时看发出格。
 *
 * <p>形状更新里 {@code neighborPos} 是发出格，{@code pos} 是接收格。
 * 普通方块任一格的 {@code block-update} 有效拒绝就取消。
 * 接收格是下落方块时只看该格的 {@code block-gravity}。
 * 滴水石按普通方块处理，形状更新照常重算粗细；它开始下落靠形状更新里预约的计划刻，
 * 预约和执行仍各自按 {@code block-gravity} 把关，见 {@link SpeleothemFallMixin}。
 * 接收格和发出格是同一种门时不取消，门的两扇靠这条更新同步开合。
 * {@code executeUpdate} 的参数没有发出格坐标，发出端在收集器里取消。
 * 这里的接收格是活塞时看 {@code pistons}，其它方块看 {@code block-update}。
 * 不是 {@link ServerLevel} 时不拦截。</p>
 */
@Mixin(NeighborUpdater.class)
public interface NeighborUpdaterMixin {

    /**
     * 接收格有效拒绝时不跑这次邻居更新。
     *
     * @param level 世界
     * @param state 接收格当前状态
     * @param pos 接收格
     * @param changedBlock 发出更新的方块类型
     * @param orientation 红石实验方向，普通游戏里通常为空
     * @param movedByPiston 是否由活塞移动引起
     * @param ci 回调信息
     */
    @Inject(method = "executeUpdate", at = @At("HEAD"), cancellable = true)
    private static void wgf$denyUpdate(Level level, BlockState state, BlockPos pos, Block changedBlock,
                                       @Nullable Orientation orientation, boolean movedByPiston, CallbackInfo ci) {
        if (!(level instanceof ServerLevel server) || state == null) {
            return;
        }
        if (BlockUpdateRules.isPiston(state)
                ? SectionUpdateCache.denies(server, pos, Flags.PISTONS)
                : SectionUpdateCache.denies(server, pos, Flags.BLOCK_UPDATE)) {
            ci.cancel();
        }
    }

    /**
     * 按发出格和接收格取消形状更新。两扇门之间的形状更新照常执行，接收格是下落方块时只看该格的
     * {@code block-gravity}。
     *
     * <p>原版只改被右键的那一扇，另一扇在形状更新里采用对方的状态。拆掉一扇时发出格已经不是门，
     * 不满足这里的条件，另一扇照常留下。</p>
     *
     * @param level 世界
     * @param direction 从接收格看向发出格的方向
     * @param pos 接收格
     * @param neighborPos 发出格
     * @param neighborState 发出格的状态
     * @param updateFlags 原版更新标记
     * @param updateLimit 剩余连锁次数
     * @param ci 回调信息
     */
    @Inject(method = "executeShapeUpdate", at = @At("HEAD"), cancellable = true)
    private static void wgf$denyShape(LevelAccessor level, Direction direction, BlockPos pos, BlockPos neighborPos,
                                      BlockState neighborState, int updateFlags, int updateLimit, CallbackInfo ci) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        Block block = level.getBlockState(pos).getBlock();
        if (block instanceof FallingBlock) {
            if (SectionUpdateCache.denies(server, pos, Flags.BLOCK_GRAVITY)) {
                ci.cancel();
            }
            return;
        }
        if (block instanceof DoorBlock && neighborState.getBlock() == block) {
            return;
        }
        if (SectionUpdateCache.denies(server, neighborPos, Flags.BLOCK_UPDATE)
                || SectionUpdateCache.denies(server, pos, Flags.BLOCK_UPDATE)) {
            ci.cancel();
        }
    }
}
