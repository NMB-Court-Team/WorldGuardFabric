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
 * 末影人放下方块之前检查 {@code enderman-grief}。
 *
 * <p>拒绝时不写入方块，末影人继续携带原来的方块。</p>
 */
@Mixin(targets = "net.minecraft.world.entity.monster.EnderMan$EndermanLeaveBlockGoal")
public class EndermanPlaceBlockMixin {

    /**
     * 在写入方块之前取消被拒绝的放下。
     *
     * @param ci 回调
     * @param level 世界
     * @param pos 将要放下的位置
     */
    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"),
            cancellable = true)
    private void wgf$guardPlace(CallbackInfo ci, @Local Level level, @Local(ordinal = 0) BlockPos pos) {
        if (FabricWorldRules.denyEndermanGrief(level, pos)) {
            ci.cancel();
        }
    }
}
