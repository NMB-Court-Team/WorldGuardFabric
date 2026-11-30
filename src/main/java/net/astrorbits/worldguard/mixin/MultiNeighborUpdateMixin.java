package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.protection.flags.Flags;
import net.astrorbits.worldguard.dynamics.BlockUpdateRules;
import net.astrorbits.worldguard.dynamics.SectionUpdateCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import javax.annotation.Nullable;

/**
 * 六个方向的邻居更新在这里同时知道发出格和接收格。
 *
 * <p>发出格的 {@code block-update} 有效拒绝时，接收格不是被允许的活塞就不调用更新。
 * 被允许的活塞是 {@code pistons} 有效允许。接收格自己的开关仍由
 * {@link NeighborUpdaterMixin} 判断。不是 {@link ServerLevel} 时原样执行。</p>
 */
@Mixin(targets = "net.minecraft.world.level.redstone.CollectingNeighborUpdater$MultiNeighborUpdate")
public abstract class MultiNeighborUpdateMixin {

    @Shadow
    private BlockPos sourcePos;

    /**
     * 发出格冻结且接收格不是被允许的活塞时，跳过这次邻居更新。
     *
     * @param level 世界
     * @param state 接收格状态
     * @param pos 接收格
     * @param changedBlock 发出更新的方块类型
     * @param orientation 红石实验方向
     * @param movedByPiston 是否由活塞移动引起
     * @param original 原版调用
     */
    @WrapOperation(method = "runNext", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/redstone/NeighborUpdater;executeUpdate(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/redstone/Orientation;Z)V"))
    private void wgf$denySource(Level level, BlockState state, BlockPos pos, Block changedBlock,
                                @Nullable Orientation orientation, boolean movedByPiston, Operation<Void> original) {
        if (level instanceof ServerLevel server
                && SectionUpdateCache.denies(server, this.sourcePos, Flags.BLOCK_UPDATE)) {
            BlockState target = level.getBlockState(pos);
            boolean allowedPiston = BlockUpdateRules.isPiston(target)
                    && !SectionUpdateCache.denies(server, pos, Flags.PISTONS);
            if (!allowedPiston) {
                return;
            }
        }
        original.call(level, state, pos, changedBlock, orientation, movedByPiston);
    }
}
