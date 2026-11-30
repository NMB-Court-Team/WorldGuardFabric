package net.astrorbits.worldguard.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.astrorbits.worldguard.clientsync.ClientFreezeMask;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 服务端方块包落到客户端时清掉邻居更新位。
 *
 * <p>{@code ClientboundBlockUpdatePacket} 使用标记 19，其中已含位 16，不会重跑形状更新，但会重跑邻居更新。
 * 变化格被冻结掩码标记时清掉位 1（{@code UPDATE_NEIGHBORS}）。发给客户端的位 2 仍保留，方块状态会写上。
 * 位图为空的均匀段视为整段冻结。</p>
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelFreezeMixin {

    /**
     * 变化格被标记时去掉邻居更新位，再交给原版写入。
     *
     * @param level 客户端世界
     * @param pos 变化的方块
     * @param blockState 服务端确认的状态
     * @param updateFlags 原版传入的更新标记
     * @param updateLimit 剩余连锁次数
     * @param original 父类写入
     * @return 原版写入是否成功
     */
    @WrapOperation(method = "setServerVerifiedBlockState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z"))
    private boolean wgf$clearNeighborBit(ClientLevel level, BlockPos pos, BlockState blockState, int updateFlags,
                                         int updateLimit, Operation<Boolean> original) {
        if (ClientFreezeMask.frozen(pos)) {
            updateFlags &= ~1;
        }
        return original.call(level, pos, blockState, updateFlags, updateLimit);
    }
}
