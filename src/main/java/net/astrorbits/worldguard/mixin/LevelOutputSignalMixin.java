package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.protection.flags.Flags;
import net.astrorbits.worldguard.dynamics.SectionUpdateCache;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 比较器读取的邻居通知。
 *
 * <p>发出格的 {@code block-update} 有效拒绝时，不向旁边的比较器发邻居更新。
 * 不是服务端世界时不拦截。</p>
 */
@Mixin(Level.class)
public abstract class LevelOutputSignalMixin {

    /**
     * 发出格冻结时直接返回。
     *
     * @param pos 发出比较器信号的方块
     * @param changedBlock 该方块的类型
     * @param ci 回调信息
     */
    @Inject(method = "updateNeighbourForOutputSignal", at = @At("HEAD"), cancellable = true)
    private void wgf$skipComparators(BlockPos pos, Block changedBlock, CallbackInfo ci) {
        if (SectionUpdateCache.denies((Level) (Object) this, pos, Flags.BLOCK_UPDATE)) {
            ci.cancel();
        }
    }
}
