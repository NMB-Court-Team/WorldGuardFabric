package net.astrorbits.worldguard.mixinhelper;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.DoorInteractGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 读取正在与门交互的生物。
 */
@Mixin(DoorInteractGoal.class)
public interface DoorMobAccess {

    /**
     * @return 这项目标上的生物
     */
    @Accessor("mob")
    Mob wgf$mob();
}
