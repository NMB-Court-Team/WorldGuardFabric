package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.MushroomBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 蘑菇随机刻扩散和骨粉长成巨型蘑菇都看 {@code mushroom-growth}。
 *
 * <p>{@code dynamics.disable-mushroom-spread} 为 {@code true} 时两者都不发生，与区域开关无关。</p>
 */
@Mixin(MushroomBlock.class)
public class MushroomGrowthMixin {

    /**
     * 拒绝时不在空位放上新的蘑菇。
     *
     * @param level 世界
     * @param pos 新蘑菇的位置
     * @param state 将要写入的蘑菇
     * @param flags 方块更新标志
     * @param original 原始写入
     * @return 是否实际写入
     */
    @WrapOperation(method = "randomTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean wgf$guardSpread(ServerLevel level, BlockPos pos, BlockState state, int flags, Operation<Boolean> original) {
        if (FabricWorldRules.denyMushroomGrowth(level, pos)) {
            return false;
        }
        return original.call(level, pos, state, flags);
    }

    /**
     * 拒绝时不把这朵蘑菇长成巨型蘑菇。
     *
     * @param level 世界
     * @param pos 蘑菇位置
     * @param state 当前蘑菇
     * @param random 随机源
     * @param cir 返回值回调
     */
    @Inject(method = "growMushroom", at = @At("HEAD"), cancellable = true)
    private void wgf$guardGrow(ServerLevel level, BlockPos pos, BlockState state, RandomSource random,
                               CallbackInfoReturnable<Boolean> cir) {
        if (FabricWorldRules.denyMushroomGrowth(level, pos)) {
            cir.setReturnValue(false);
        }
    }
}
