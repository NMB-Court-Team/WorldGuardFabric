package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 末影人拿起方块之前检查 {@code enderman-grief}。
 *
 * <p>拒绝时方块留在原地，这次拿起也不进入携带状态。</p>
 */
@Mixin(targets = "net.minecraft.world.entity.monster.EnderMan$EndermanTakeBlockGoal")
public class EndermanTakeBlockMixin {

    /**
     * 在移除方块之前取消被拒绝的拿起。
     *
     * @param ci 回调
     * @param level 世界
     * @param pos 将要拿起的位置
     */
    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"),
            cancellable = true)
    private void wgf$guardTake(CallbackInfo ci, @Local Level level, @Local(ordinal = 0) BlockPos pos) {
        if (FabricWorldRules.denyEndermanGrief(level, pos)) {
            ci.cancel();
        }
    }
}
