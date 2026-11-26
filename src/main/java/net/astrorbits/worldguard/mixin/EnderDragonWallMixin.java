package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 末影龙撞碎方块之前检查 {@code enderdragon-block-damage}。
 *
 * <p>被拒绝的方块留在原地，也不会被记成撞墙，龙仍可能穿过去。
 * 这一轮没有拆掉任何方块时，原版不播放破块粒子。原版只在生物破坏开启、且方块不属于龙免疫标签时才会拆到这里。</p>
 */
@Mixin(EnderDragon.class)
public class EnderDragonWallMixin {

    /**
     * 跳过被拒绝的方块移除。
     *
     * @param level 末地
     * @param pos 方块位置
     * @param drop 是否掉落物品
     * @param original 原始移除
     * @return 方块被移除时返回 {@code true}
     */
    @WrapOperation(method = "checkWalls", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean wgf$guardWall(ServerLevel level, BlockPos pos, boolean drop, Operation<Boolean> original) {
        if (FabricWorldRules.denyDragonBlockDamage(level, pos)) {
            return false;
        }
        return original.call(level, pos, drop);
    }
}
