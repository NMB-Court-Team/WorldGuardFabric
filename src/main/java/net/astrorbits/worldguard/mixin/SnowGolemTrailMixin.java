package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 雪傀儡放雪之前检查 {@code snowman-trails}。
 *
 * <p>被拒绝的那一格不出现雪。写入被跳过后，原版仍会在这一格发出方块放置事件。
 * 生物破坏规则关闭时，原版不会进入这次写入。</p>
 */
@Mixin(SnowGolem.class)
public class SnowGolemTrailMixin {

    /**
     * 跳过被拒绝的雪层。
     *
     * @param level 世界
     * @param pos 雪的位置
     * @param state 雪层
     * @param original 原始写入
     * @return 实际写入时返回 {@code true}
     */
    @WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean wgf$guardSnow(Level level, BlockPos pos, BlockState state, Operation<Boolean> original) {
        if (FabricWorldRules.denySnowmanTrail(level, pos)) {
            return false;
        }
        return original.call(level, pos, state);
    }
}
