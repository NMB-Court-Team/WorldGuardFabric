package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 拦截降水造成的结冰与积雪。
 *
 * <p>结冰同时看 {@code dynamics.disable-ice-formation} 和 {@code ice-form}。
 * 积雪同时看 {@code dynamics.disable-snow-formation}、{@code dynamics.snow-fall-blocks} 和 {@code snow-fall}。</p>
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelPrecipitationMixin {

    /**
     * 拦截结冰用的方块写入。
     *
     * @param level 世界
     * @param pos 目标位置
     * @param state 将要写入的方块状态
     * @param original 原始调用
     * @return 是否实际写入
     */
    @WrapOperation(
            method = "tickPrecipitation",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",
                    ordinal = 0))
    private boolean wgf$denyIce(ServerLevel level, BlockPos pos, BlockState state, Operation<Boolean> original) {
        if (FabricWorldRules.denyIceForm(level, pos)) {
            return false;
        }
        return original.call(level, pos, state);
    }

    /**
     * 拦截积雪层数增加。
     *
     * @param level 世界
     * @param pos 目标位置
     * @param state 将要写入的方块状态
     * @param original 原始调用
     * @return 是否实际写入
     */
    @WrapOperation(
            method = "tickPrecipitation",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",
                    ordinal = 1))
    private boolean wgf$denySnowLayer(ServerLevel level, BlockPos pos, BlockState state, Operation<Boolean> original) {
        if (FabricWorldRules.denySnowFall(level, pos)) {
            return false;
        }
        return original.call(level, pos, state);
    }

    /**
     * 拦截新落下的雪。
     *
     * @param level 世界
     * @param pos 目标位置
     * @param state 将要写入的方块状态
     * @param original 原始调用
     * @return 是否实际写入
     */
    @WrapOperation(
            method = "tickPrecipitation",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",
                    ordinal = 2))
    private boolean wgf$denySnow(ServerLevel level, BlockPos pos, BlockState state, Operation<Boolean> original) {
        if (FabricWorldRules.denySnowFall(level, pos)) {
            return false;
        }
        return original.call(level, pos, state);
    }
}
