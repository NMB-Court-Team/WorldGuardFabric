package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 海龟蛋被踩碎之前检查世界配置。
 *
 * <p>潜行踩踏和僵尸摔落不会进入 {@code destroyEgg}。普通踩踏的随机上界是 100，
 * 非僵尸摔落是 3。玩家看
 * {@code turtle-egg.disable-player-trampling}，其他生物看
 * {@code turtle-egg.disable-creature-trampling}。</p>
 */
@Mixin(TurtleEggBlock.class)
public class TurtleEggTrampleMixin {

    /**
     * 取消被配置禁止的踩碎。
     *
     * @param level 世界
     * @param state 蛋的状态
     * @param pos 蛋的位置
     * @param entity 踩踏者
     * @param randomness 原版的随机分母
     * @param ci 回调
     */
    @Inject(method = "destroyEgg", at = @At("HEAD"), cancellable = true)
    private void wgf$guardEgg(Level level, BlockState state, BlockPos pos, Entity entity, int randomness,
                              CallbackInfo ci) {
        if (FabricWorldRules.denyTurtleEggTrample(entity, level, pos)) {
            ci.cancel();
        }
    }
}
