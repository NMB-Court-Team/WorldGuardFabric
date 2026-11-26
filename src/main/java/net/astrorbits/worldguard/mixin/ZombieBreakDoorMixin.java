package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.astrorbits.worldguard.mixinhelper.DoorMobAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.BreakDoorGoal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 僵尸拆掉木门之前检查世界配置。
 *
 * <p>只受 {@code mobs.block-zombie-door-destruction} 控制。同一个目标方法也会被卫道士使用，
 * 非僵尸仍按原版拆门。僵尸被拒绝时门留在原地，这一次的破坏音效和粒子仍会播放。</p>
 */
@Mixin(BreakDoorGoal.class)
public class ZombieBreakDoorMixin {

    /**
     * 配置要求时留下僵尸面前的门。
     *
     * @param level 世界
     * @param pos 门的位置
     * @param drop 是否掉落物品
     * @param original 原始移除
     * @return 门被移除时返回 {@code true}
     */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean wgf$guardDoor(Level level, BlockPos pos, boolean drop, Operation<Boolean> original) {
        if (((DoorMobAccess) (Object) this).wgf$mob() instanceof Zombie && FabricWorldRules.denyZombieDoor(level)) {
            return false;
        }
        return original.call(level, pos, drop);
    }
}
