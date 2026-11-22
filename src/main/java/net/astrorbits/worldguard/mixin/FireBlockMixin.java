package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截火焰的自然蔓延与烧毁。
 */
@Mixin(FireBlock.class)
public abstract class FireBlockMixin {

    /**
     * 在火焰蔓延前检查区域规则。
     *
     * @param level 世界
     * @param pos 火焰位置
     * @param chance 随机阈值
     * @param random 随机源
     * @param age 火焰年龄
     * @param ci 回调信息
     */
    @Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
    private void wgf$denyFireSpread(Level level, BlockPos pos, int chance, RandomSource random, int age, CallbackInfo ci) {
        if (FabricWorldRules.denyFireSpread(level, pos)) {
            ci.cancel();
        }
    }
}
