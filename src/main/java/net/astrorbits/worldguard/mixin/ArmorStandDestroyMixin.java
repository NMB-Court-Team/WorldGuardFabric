package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.cause.Cause;
import net.astrorbits.worldguard.event.FabricEventRegistrar;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 盔甲架受伤并可能被破坏之前派发移除事件。
 *
 * <p>{@code mobs.block-armor-stand-destroy} 为 true 时，爆炸、火焰和攻击都不会拆掉盔甲架。</p>
 */
@Mixin(ArmorStand.class)
public abstract class ArmorStandDestroyMixin {

    /**
     * 受伤前询问移除监听器。
     *
     * @param level  服务端世界
     * @param source 伤害来源
     * @param damage 伤害值
     * @param cir    返回值回调
     */
    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void wgf$guardHurt(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
        Cause cause = source.getEntity() == null ? Cause.unknown() : Cause.create(source.getEntity());
        if (FabricEventRegistrar.denyRemoval((ArmorStand) (Object) this, cause)) {
            cir.setReturnValue(false);
        }
    }
}
