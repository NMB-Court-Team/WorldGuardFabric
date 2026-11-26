package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import javax.annotation.Nullable;

/**
 * 耕地随机刻里的湿度变化和干成泥土。
 *
 * <p>湿度增减看 {@code dynamics.disable-soil-moisture-change} 和 {@code moisture-change}。
 * 湿度已经是 0 时变成泥土看 {@code dynamics.disable-soil-dehydration} 和 {@code soil-dry}。
 * 配置为 {@code true} 时与区域开关无关。踩踏不经过这里。</p>
 */
@Mixin(FarmlandBlock.class)
public class FarmlandMoistureMixin {

    /**
     * 拒绝时不改湿度。
     *
     * @param level 世界
     * @param pos 耕地位置
     * @param state 将要写入的湿度
     * @param flags 方块更新标志
     * @param original 原始写入
     * @return 是否实际写入
     */
    @WrapOperation(method = "randomTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean wgf$guardMoisture(ServerLevel level, BlockPos pos, BlockState state, int flags, Operation<Boolean> original) {
        if (FabricWorldRules.denyMoistureChange(level, pos)) {
            return false;
        }
        return original.call(level, pos, state, flags);
    }

    /**
     * 拒绝时耕地保持耕地，不变成泥土。
     *
     * @param source 导致变化的实体，随机刻这条路径为 {@code null}
     * @param state 当前耕地
     * @param level 世界
     * @param pos 耕地位置
     * @param original 原始变泥土
     */
    @WrapOperation(method = "randomTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/FarmlandBlock;turnToDirt(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V"))
    private void wgf$guardDry(@Nullable Entity source, BlockState state, Level level, BlockPos pos, Operation<Void> original) {
        if (level instanceof ServerLevel server && FabricWorldRules.denySoilDry(server, pos)) {
            return;
        }
        original.call(source, state, level, pos);
    }
}
