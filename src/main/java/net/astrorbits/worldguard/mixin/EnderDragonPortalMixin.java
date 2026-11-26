package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 末影龙死亡时，在放置退出传送门之前检查世界配置。
 *
 * <p>只包住 {@code setDragonKilled} 里的那一次 {@code spawnExitPortal}。
 * 重生、中止重生和缺门补放仍会放置。龙蛋和折跃门仍由原版放置。</p>
 */
@Mixin(EnderDragonFight.class)
public class EnderDragonPortalMixin {

    @Shadow
    private ServerLevel level;

    /**
     * 配置要求时跳过龙死亡这次退出传送门。
     *
     * @param fight 这场龙战
     * @param activated 传送门是否激活
     * @param original 原始放置
     */
    @WrapOperation(method = "setDragonKilled", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/dimension/end/EnderDragonFight;spawnExitPortal(Z)V"))
    private void wgf$guardPortal(EnderDragonFight fight, boolean activated, Operation<Void> original) {
        if (this.level != null && FabricWorldRules.denyDragonPortal(this.level)) {
            return;
        }
        original.call(fight, activated);
    }
}
