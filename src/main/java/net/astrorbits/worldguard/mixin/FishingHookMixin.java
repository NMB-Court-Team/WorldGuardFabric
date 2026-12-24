package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldguard.fabric.event.WGEventBus;
import com.sk89q.worldguard.fabric.event.entity.DamageEntityEvent;
import com.sk89q.worldguard.fabric.util.FabricEntityKinds;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 收竿直接改变实体速度，既不经过右键回调，也不触发受伤方法。 */
@Mixin(FishingHook.class)
public abstract class FishingHookMixin {

    @Inject(method = "retrieve", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/projectile/FishingHook;pullEntity(Lnet/minecraft/world/entity/Entity;)V"),
            cancellable = true)
    private void wgf$guardPull(ItemStack rod, CallbackInfoReturnable<Integer> cir) {
        FishingHook hook = (FishingHook) (Object) this;
        Entity target = hook.getHookedIn();
        // 按上游鱼钩命中时的伤害规则检查，不能用展示框旋转权限拉动实体。
        if (FabricEntityKinds.isConsideredBuildingIfUsed(target)
                && WGEventBus.fire(new DamageEntityEvent(Cause.create(hook), target)).isCancelled()) {
            hook.discard();
            cir.setReturnValue(0);
        }
    }
}
