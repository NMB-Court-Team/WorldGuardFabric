package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BigDripleafBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 实体踩上垂滴叶并使其开始倾斜之前检查 {@code use-dripleaf}。
 *
 * <p>只在标志为拒绝时取消。骨粉催生走方块使用，不经过这里。</p>
 */
@Mixin(BigDripleafBlock.class)
public class BigDripleafTiltMixin {

    /**
     * 拒绝时不把垂滴叶改成不稳定倾斜。
     *
     * @param state 当前方块状态
     * @param level 世界
     * @param pos 垂滴叶位置
     * @param entity 踩在叶面上的实体
     * @param effectApplier 方块内部效果
     * @param isPrecise 是否为精确碰撞
     * @param ci 回调
     */
    @Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
    private void wgf$guardTilt(BlockState state, Level level, BlockPos pos, Entity entity,
                               InsideBlockEffectApplier effectApplier, boolean isPrecise, CallbackInfo ci) {
        if (FabricWorldRules.denyDripleaf(level, null, pos)) {
            ci.cancel();
        }
    }
}
