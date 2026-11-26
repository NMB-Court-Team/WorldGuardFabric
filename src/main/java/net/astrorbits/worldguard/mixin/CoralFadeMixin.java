package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.CoralBlock;
import net.minecraft.world.level.block.CoralFanBlock;
import net.minecraft.world.level.block.CoralWallFanBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 珊瑚方块、珊瑚扇和墙上珊瑚扇缺水死亡时检查 {@code coral-fade}。
 *
 * <p>{@code dynamics.disable-coral-block-fade} 为 {@code true} 时不变成死亡珊瑚，与区域开关无关。</p>
 */
@Mixin({CoralBlock.class, CoralFanBlock.class, CoralWallFanBlock.class})
public class CoralFadeMixin {

    /**
     * 拒绝时保持活珊瑚。
     *
     * @param level 世界
     * @param pos 珊瑚位置
     * @param state 将要写入的死亡珊瑚
     * @param flags 方块更新标志
     * @param original 原始写入
     * @return 是否实际写入
     */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean wgf$guardFade(ServerLevel level, BlockPos pos, BlockState state, int flags, Operation<Boolean> original) {
        if (FabricWorldRules.denyCoralFade(level, pos)) {
            return false;
        }
        return original.call(level, pos, state, flags);
    }
}
