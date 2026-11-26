package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.enchantment.effects.ReplaceDisk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 冰霜行者把水换成霜冰时检查 {@code frosted-ice-form}。
 *
 * <p>只有明确拒绝才不写入。未设置不干预。写成其他方块的替换不经过这次判断。</p>
 */
@Mixin(ReplaceDisk.class)
public class FrostedIceFormMixin {

    /**
     * 将要写入的方块是霜冰且该位置拒绝时，不替换。
     *
     * @param level 世界
     * @param pos 将要变成霜冰的位置
     * @param state 将要写入的方块
     * @param original 原始写入
     * @return 是否实际写入
     */
    @WrapOperation(method = "apply", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean wgf$guardFrost(ServerLevel level, BlockPos pos, BlockState state, Operation<Boolean> original) {
        if (state.is(Blocks.FROSTED_ICE) && FabricWorldRules.denyFrostedIceForm(level, pos)) {
            return false;
        }
        return original.call(level, pos, state);
    }
}
