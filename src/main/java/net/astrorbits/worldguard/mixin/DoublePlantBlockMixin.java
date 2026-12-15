package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.protection.flags.Flags;
import net.astrorbits.worldguard.dynamics.SectionUpdateCache;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 创造模式拆上半扇门或上半株植物时，下面那一格是否跟着消失。
 *
 * <p>原版在 {@link DoublePlantBlock#preventDropFromBottomPart} 里直接把下面那一格设成空气或水，
 * 这一步不经过邻居更新。被拆的格和它下面那一格任一格的 {@code block-update} 有效拒绝时，
 * 这一步跳过，下面那一格留在原地。门和所有双格植物都经过这里。</p>
 *
 * <p>不经过这里的拆除里，另一半靠形状更新消失，形状更新在这两格任一被拒绝时同样取消，
 * 所以同一处各种拆除方式的结果一致。不是服务端世界时不拦截。</p>
 */
@Mixin(DoublePlantBlock.class)
public abstract class DoublePlantBlockMixin {

    /**
     * 两格里任一格冻结时不改下面那一格。
     *
     * @param level 世界
     * @param pos 玩家正在拆的格。原版只在它是上半部分时才动下面那一格
     * @param state 被拆的方块状态
     * @param player 拆除的玩家
     * @param ci 回调信息
     */
    @Inject(method = "preventDropFromBottomPart", at = @At("HEAD"), cancellable = true)
    private static void wgf$keepLower(Level level, BlockPos pos, BlockState state, Player player, CallbackInfo ci) {
        BlockPos lowerPos = pos.below();
        if (SectionUpdateCache.denies(level, pos, Flags.BLOCK_UPDATE)
                || SectionUpdateCache.denies(level, lowerPos, Flags.BLOCK_UPDATE)) {
            ci.cancel();
        }
    }
}
