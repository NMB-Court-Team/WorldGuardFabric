package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 实体开始骑乘时检查 {@code ride} 与 {@code mobs.block-vehicle-entry}。
 *
 * <p>返回 {@code false} 时骑乘不会建立。玩家只受 {@code ride} 约束；
 * 非玩家进入船或矿车时受世界配置约束。</p>
 */
@Mixin(Entity.class)
public class EntityStartRidingMixin {

    /**
     * 在改写骑乘关系之前取消被拒绝的上马。
     *
     * @param entityToRide 被骑的实体
     * @param force 是否跳过原版的可骑乘检查
     * @param sendEventAndTriggers 是否发送骑乘事件
     * @param cir 返回值回调
     */
    @Inject(method = "startRiding(Lnet/minecraft/world/entity/Entity;ZZ)Z", at = @At("HEAD"), cancellable = true)
    private void wgf$guardRide(Entity entityToRide, boolean force, boolean sendEventAndTriggers,
                               CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (FabricWorldRules.denyStartRiding(self, entityToRide)) {
            cir.setReturnValue(false);
        }
    }
}
