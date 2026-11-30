package net.astrorbits.worldguard.mixin.client;

import net.astrorbits.worldguard.clientsync.ClientFreezeMask;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.NeighborUpdater;
import net.minecraft.world.level.redstone.Orientation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 客户端邻居更新的接收端。
 *
 * <p>目标格被冻结掩码标记时取消。区域外的拉杆因此不会在客户端点亮区域内的灯。
 * 服务端世界不看这份掩码。</p>
 */
@Mixin(NeighborUpdater.class)
public interface ClientNeighborFreezeMixin {

    /**
     * 目标格被标记时不跑客户端邻居更新。
     *
     * @param level 世界
     * @param state 目标格状态
     * @param pos 目标格
     * @param changedBlock 发出更新的方块类型
     * @param orientation 红石实验方向
     * @param movedByPiston 是否由活塞移动引起
     * @param ci 回调信息
     */
    @Inject(method = "executeUpdate", at = @At("HEAD"), cancellable = true)
    private static void wgf$denyFrozenTarget(Level level, BlockState state, BlockPos pos, Block changedBlock,
                                             Orientation orientation, boolean movedByPiston, CallbackInfo ci) {
        if (level != null && level.isClientSide() && ClientFreezeMask.frozen(pos)) {
            ci.cancel();
        }
    }
}
