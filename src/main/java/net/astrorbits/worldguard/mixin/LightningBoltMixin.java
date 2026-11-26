package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 雷击引火、命中生物、给避雷针充能和清理铜锈。
 *
 * <p>{@code lightning} 为拒绝，或落点在 {@code weather.prevent-lightning-strike-blocks} 里时，
 * 这四件事都不发生。{@code weather.disable-lightning-strike-fire} 只取消引火，
 * 命中、充能和清锈仍按原版进行。未设置 {@code lightning} 时不因标志拦截。</p>
 */
@Mixin(LightningBolt.class)
public class LightningBoltMixin {

    /**
     * 不应引火时跳过这次点火。
     *
     * @param bolt 这道闪电
     * @param additionalSources 额外火源数量
     * @param original 原始点火
     */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LightningBolt;spawnFire(I)V"))
    private void wgf$guardFire(LightningBolt bolt, int additionalSources, Operation<Void> original) {
        if (bolt.level() instanceof ServerLevel level && FabricWorldRules.denyLightningFire(level, bolt.blockPosition())) {
            return;
        }
        original.call(bolt, additionalSources);
    }

    /**
     * 整次雷击被拒绝时不命中生物。
     *
     * @param entity 将被命中的生物
     * @param level 世界
     * @param bolt 这道闪电
     * @param original 原始命中
     */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;thunderHit(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LightningBolt;)V"))
    private void wgf$guardHit(Entity entity, ServerLevel level, LightningBolt bolt, Operation<Void> original) {
        if (FabricWorldRules.denyLightningStrike(level, bolt.blockPosition())) {
            return;
        }
        original.call(entity, level, bolt);
    }

    /**
     * 整次雷击被拒绝时不给避雷针充能。
     *
     * @param bolt 这道闪电
     * @param original 原始充能
     */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LightningBolt;powerLightningRod()V"))
    private void wgf$guardRod(LightningBolt bolt, Operation<Void> original) {
        if (bolt.level() instanceof ServerLevel level && FabricWorldRules.denyLightningStrike(level, bolt.blockPosition())) {
            return;
        }
        original.call(bolt);
    }

    /**
     * 整次雷击被拒绝时不清理铜锈。
     *
     * @param level 世界
     * @param struckPos 落点
     * @param original 原始清理
     */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LightningBolt;clearCopperOnLightningStrike(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V"))
    private void wgf$guardCopper(Level level, BlockPos struckPos, Operation<Void> original) {
        if (level instanceof ServerLevel server && FabricWorldRules.denyLightningStrike(server, struckPos)) {
            return;
        }
        original.call(level, struckPos);
    }
}
