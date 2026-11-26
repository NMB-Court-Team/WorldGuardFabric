package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BooleanSupplier;

/**
 * 漏斗向容器放入或从容器取出物品时的区域检查。
 *
 * <p>{@code event-handling.ignore-hopper-item-move-events} 为 {@code true} 时不检查。
 * 被拒绝时取消这次搬运；{@code break-hoppers-on-denied-move} 为 {@code true} 时改为拆掉漏斗。</p>
 */
@Mixin(HopperBlockEntity.class)
public abstract class HopperBlockEntityMixin {

    /**
     * 原版的漏斗冷却判断。冷却中这一刻不会搬运。
     *
     * @return 仍在冷却时返回 {@code true}
     */
    @Shadow
    private boolean isOnCooldown() {
        return false;
    }

    /**
     * 在漏斗搬运开始前检查输出方向和上方的位置。
     *
     * <p>冷却中的漏斗本刻不会搬运，这里直接返回，避免把还在冷却的漏斗拆掉。</p>
     *
     * @param level 世界
     * @param pos 漏斗位置
     * @param state 漏斗方块状态
     * @param entity 漏斗
     * @param action 原版吸入动作，这里不调用
     * @param cir 返回值回调，取消时这次不搬运
     */
    @Inject(method = "tryMoveItems", at = @At("HEAD"), cancellable = true)
    private static void wgf$guardMove(Level level, BlockPos pos, BlockState state, HopperBlockEntity entity,
                                      BooleanSupplier action, CallbackInfoReturnable<Boolean> cir) {
        if (((HopperBlockEntityMixin) (Object) entity).isOnCooldown()) {
            return;
        }
        if (FabricWorldRules.denyHopperMove(level, pos, state, entity)) {
            cir.setReturnValue(false);
        }
    }
}
