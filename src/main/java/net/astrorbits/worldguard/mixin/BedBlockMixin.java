package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.protection.flags.Flags;
import net.astrorbits.worldguard.dynamics.SectionUpdateCache;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 创造模式拆床脚时，床头是否跟着消失。
 *
 * <p>原版在 {@link BedBlock#playerWillDestroy} 里直接把床头设成空气并播放破碎效果，
 * 这两步不经过邻居更新。床脚和床头任一格的 {@code block-update} 有效拒绝时两步都跳过，
 * 床头留在原地。</p>
 *
 * <p>不经过这里的拆除里床头靠形状更新消失，形状更新在这两格任一被拒绝时同样取消，
 * 所以同一处各种拆除方式的结果一致。不是服务端世界时原样执行。</p>
 */
@Mixin(BedBlock.class)
public abstract class BedBlockMixin {

    /**
     * 两格里任一格冻结时不改床头。
     *
     * @param target      被要求写入的世界，与 {@code level} 是同一个
     * @param headPos     床头
     * @param air         原版要写入的空气
     * @param updateFlags 原版更新标记
     * @param level       世界
     * @param pos         玩家正在拆的床脚
     * @param state       被拆的方块状态
     * @param player      拆除的玩家
     * @return 是否执行原版的写入
     */
    @WrapOperation(method = "playerWillDestroy", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean wgf$keepHead(Level target, BlockPos headPos, BlockState air, int updateFlags,
                                 Operation<Boolean> original, Level level, BlockPos pos, BlockState state, Player player) {
        if (!wgf$frozenEither(level, pos, headPos)) {
            return original.call(target, headPos, air, updateFlags);
        } else {
            return false;
        }
    }

    /**
     * 两格里任一格冻结时不播床头的破碎效果。
     *
     * @param target 被要求播放的世界，与 {@code level} 是同一个
     * @param source 原版传入的播放者
     * @param type 原版的事件编号
     * @param headPos 床头
     * @param data 原版的事件参数
     * @param level 世界
     * @param pos 玩家正在拆的床脚
     * @param state 被拆的方块状态
     * @param player 拆除的玩家
     * @return 是否执行原版的播放
     */
    @WrapWithCondition(method = "playerWillDestroy", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;levelEvent(Lnet/minecraft/world/entity/Entity;ILnet/minecraft/core/BlockPos;I)V"))
    private boolean wgf$keepHeadParticles(Level target, Entity source, int type, BlockPos headPos, int data,
                                          Level level, BlockPos pos, BlockState state, Player player) {
        return !wgf$frozenEither(level, pos, headPos);
    }

    /**
     * 两格里是否至少有一格的 {@code block-update} 为有效拒绝。
     *
     * @param level 世界
     * @param brokenPos 玩家正在拆的格
     * @param otherPos 另一格
     * @return 任一格被拒绝时返回 {@code true}
     */
    @Unique
    private static boolean wgf$frozenEither(Level level, BlockPos brokenPos, BlockPos otherPos) {
        return SectionUpdateCache.denies(level, brokenPos, Flags.BLOCK_UPDATE)
                || SectionUpdateCache.denies(level, otherPos, Flags.BLOCK_UPDATE);
    }
}
