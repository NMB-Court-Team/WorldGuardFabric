package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Ravager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 劫掠兽撞碎树叶之前检查 {@code ravager-grief}。
 *
 * <p>被拒绝的树叶留在原地。这一轮没有拆掉树叶、并且劫掠兽站在地上时，原版仍会让它起跳。
 * 生物破坏规则关闭时，原版不会进入这次破坏。</p>
 */
@Mixin(Ravager.class)
public class RavagerLeavesMixin {

    /**
     * 跳过被拒绝的树叶。
     *
     * @param level 世界
     * @param pos 树叶位置
     * @param drop 是否掉落物品
     * @param source 劫掠兽
     * @param original 原始破坏
     * @return 树叶被破坏时返回 {@code true}
     */
    @WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;)Z"))
    private boolean wgf$guardLeaves(ServerLevel level, BlockPos pos, boolean drop, Entity source,
                                    Operation<Boolean> original) {
        if (FabricWorldRules.denyRavagerGrief(level, pos)) {
            return false;
        }
        return original.call(level, pos, drop, source);
    }
}
