package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 耕地变成泥土之前检查踩踏限制。
 *
 * <p>玩家受 {@code crops.disable-player-trampling} 和 {@code block-trampling} 约束。
 * 其他生物只受 {@code crops.disable-creature-trampling} 约束。
 * 没有来源实体时不取消。缺水，以及上方方块让耕地无法存留，都会以空来源变土。</p>
 */
@Mixin(FarmlandBlock.class)
public class FarmlandTrampleMixin {

    /**
     * 取消被拒绝的踩踏变土。
     *
     * @param sourceEntity 踩踏者；没有实体来源时为 {@code null}
     * @param state 当前耕地状态
     * @param level 世界
     * @param pos 耕地位置
     * @param ci 回调
     */
    @Inject(method = "turnToDirt", at = @At("HEAD"), cancellable = true)
    private static void wgf$guardTrample(Entity sourceEntity, BlockState state, Level level, BlockPos pos,
                                         CallbackInfo ci) {
        if (FabricWorldRules.denyCropTrample(sourceEntity, level, pos)) {
            ci.cancel();
        }
    }
}
