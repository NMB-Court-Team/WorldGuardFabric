package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 为生物改动方块接入区域保护，对应上游的 {@code EntityChangeBlockEvent}。
 *
 * <p>26.2 没有单独的事件，只能在 {@code Entity#mayInteract} 处返回 {@code false} 拦截。
 * 该钩子的调用点有限：经 {@code Projectile#mayInteract} 转发的 TNT、营火、紫颂花、
 * 饰纹陶罐与滴水石，以及着火实体在炼药锅、细雪里灭火；末影人搬方块、凋灵破坏方块等
 * 专用逻辑不经过它，覆盖面明显小于上游。</p>
 */
@Mixin(Entity.class)
public class EntityMayInteractMixin {

    @Inject(method = "mayInteract", at = @At("HEAD"), cancellable = true)
    private void wgf$checkBlockModify(ServerLevel level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (FabricWorldRules.denyBlockModify(self, level, pos)) {
            cir.setReturnValue(false);
        }
    }
}
