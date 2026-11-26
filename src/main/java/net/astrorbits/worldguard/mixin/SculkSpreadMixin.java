package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.SculkSpreader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 游戏中的幽匿充能游标蔓延前检查 {@code sculk-growth}。
 *
 * <p>世界生成中的游标会进入这次检查并立即返回，电荷保持原样。
 * 被拒绝的游标电荷清零，之后不再蔓延。
 * {@code dynamics.disable-sculk-growth} 为 {@code true}，或 {@code sculk-growth} 为拒绝时清零，配置与区域开关无关。</p>
 */
@Mixin(SculkSpreader.ChargeCursor.class)
public class SculkSpreadMixin {

    @Shadow
    private int charge;

    /**
     * 拒绝时停掉这个游标的本次更新。
     *
     * @param level 世界
     * @param originPos 催化剂原点
     * @param random 随机源
     * @param spreader 这组游标
     * @param spreadVeins 是否扩散脉络
     * @param ci 回调信息
     */
    @Inject(method = "update", at = @At("HEAD"), cancellable = true)
    private void wgf$guardSpread(LevelAccessor level, BlockPos originPos, RandomSource random, SculkSpreader spreader,
                                 boolean spreadVeins, CallbackInfo ci) {
        if (spreader.isWorldGeneration()) {
            return;
        }
        if (level instanceof ServerLevel server
                && FabricWorldRules.denySculkGrowth(server, ((SculkSpreader.ChargeCursor) (Object) this).getPos())) {
            this.charge = 0;
            ci.cancel();
        }
    }
}
