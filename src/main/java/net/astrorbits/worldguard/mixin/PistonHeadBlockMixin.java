package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.protection.flags.Flags;
import net.astrorbits.worldguard.dynamics.SectionUpdateCache;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 创造模式拆活塞头时，活塞底座是否跟着消失。
 *
 * <p>原版在 {@link PistonHeadBlock#playerWillDestroy} 里直接销毁底座，这一步不经过邻居更新。
 * 活塞头和底座任一格的 {@code block-update} 有效拒绝时这一步跳过，底座留在原地。
 * 不是服务端世界时原样执行。</p>
 *
 * <p>其余拆除里底座靠移除后的通知销毁，那份通知只在活塞头这一格的 {@code block-update}
 * 有效拒绝时跳过，见 {@link LevelChunkBlockUpdateMixin}。两格都在拒绝区域里、或只有活塞头在里面时，
 * 各种拆除方式的结果一致。</p>
 */
@Mixin(PistonHeadBlock.class)
public abstract class PistonHeadBlockMixin {

    /**
     * 两格里任一格冻结时不销毁底座。
     *
     * @param target        被要求销毁的世界，与 {@code level} 是同一个
     * @param basePos       活塞底座
     * @param dropResources 原版的掉落开关
     * @param level         世界
     * @param pos           玩家正在拆的活塞头
     * @param state         被拆的方块状态
     * @param player        拆除的玩家
     * @return 是否执行原版的销毁
     */
    @WrapOperation(method = "playerWillDestroy", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;destroyBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean wgf$keepBase(Level target, BlockPos basePos, boolean dropResources,
                                 Operation<Boolean> original, Level level, BlockPos pos, BlockState state, Player player) {
        if (!SectionUpdateCache.denies(level, pos, Flags.BLOCK_UPDATE)
            && !SectionUpdateCache.denies(level, basePos, Flags.BLOCK_UPDATE)) {
            return original.call(target, basePos, dropResources);
        } else {
            return false;
        }
    }
}
