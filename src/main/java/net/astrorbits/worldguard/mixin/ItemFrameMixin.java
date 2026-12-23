package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.cause.Cause;
import net.astrorbits.worldguard.event.FabricEventRegistrar;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.decoration.ItemFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 物品展示框里的物品被打掉之前派发移除事件。
 *
 * <p>框里有物品时受到非爆炸伤害，原版只掉落物品，展示框留在原地，并且直接返回，
 * 不会调用 {@link BlockAttachedDestroyMixin} 守着的父类 {@code hurtServer}。
 * 监听器拒绝时物品留在框里，这次伤害按未造成伤害返回，取物音效不播放。
 * 爆炸伤害不走这条路径，仍由破坏展示框的判定处理。</p>
 */
@Mixin(ItemFrame.class)
public abstract class ItemFrameMixin {

    /**
     * 原版即将只掉落框里的物品时询问移除监听器。
     *
     * @param level  服务端世界
     * @param source 伤害来源
     * @param damage 伤害值
     * @param cir    返回值回调
     */
    @Inject(method = "hurtServer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/decoration/ItemFrame;dropItem(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;Z)V"),
            cancellable = true)
    private void wgf$guardItemDrop(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
        Cause cause = source.getEntity() == null ? Cause.unknown() : Cause.create(source.getEntity());
        if (FabricEventRegistrar.denyRemoval((ItemFrame) (Object) this, cause)) {
            cir.setReturnValue(false);
        }
    }
}
