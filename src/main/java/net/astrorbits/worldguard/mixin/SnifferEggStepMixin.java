package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SnifferEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 踩上嗅探兽蛋时读取踩踏配置。
 *
 * <p>26.2 的嗅探兽蛋没有把自己踩碎的方法，{@code stepOn} 对它不做破碎。
 * 配置为 true 时这里会取消这次踩踏回调；蛋本来也不会碎。</p>
 */
@Mixin(Block.class)
public class SnifferEggStepMixin {

    /**
     * 配置禁止该踩踏者时结束这次踩踏回调。
     *
     * @param level 世界
     * @param pos 方块位置
     * @param onState 被踩的方块状态
     * @param entity 踩踏者
     * @param ci 回调
     */
    @Inject(method = "stepOn", at = @At("HEAD"), cancellable = true)
    private void wgf$guardSnifferEgg(Level level, BlockPos pos, BlockState onState, Entity entity, CallbackInfo ci) {
        if (onState.getBlock() instanceof SnifferEggBlock
                && FabricWorldRules.denySnifferEggTrample(entity, level, pos)) {
            ci.cancel();
        }
    }
}
