package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.cause.Cause;
import net.astrorbits.worldguard.event.FabricEventRegistrar;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 画、物品展示框和拴绳结被破坏、推动或挤开之前派发移除事件。
 *
 * <p>这三类路径都会直接移除悬挂实体。监听器拒绝时停在方法开头，
 * 实体留在原地，也不会掉落物品。</p>
 */
@Mixin(BlockAttachedEntity.class)
public abstract class BlockAttachedDestroyMixin {

    /**
     * 受伤并即将被拆掉之前询问移除监听器。
     *
     * @param level  服务端世界
     * @param source 伤害来源
     * @param damage 伤害值
     * @param cir    返回值回调
     */
    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void wgf$guardHurt(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
        if (wgf$deny(source.getEntity() == null ? Cause.unknown() : Cause.create(source.getEntity()))) {
            cir.setReturnValue(false);
        }
    }

    /**
     * 被推动离开附着点之前询问移除监听器。
     *
     * @param moverType 移动类型
     * @param delta     位移
     * @param ci        回调
     */
    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void wgf$guardMove(MoverType moverType, Vec3 delta, CallbackInfo ci) {
        if (delta.lengthSqr() > 0.0 && wgf$deny(Cause.unknown())) {
            ci.cancel();
        }
    }

    /**
     * 被挤开之前询问移除监听器。
     *
     * @param xa 水平位移
     * @param ya 垂直位移
     * @param za 另一水平位移
     * @param ci 回调
     */
    @Inject(method = "push", at = @At("HEAD"), cancellable = true)
    private void wgf$guardPush(double xa, double ya, double za, CallbackInfo ci) {
        if (xa * xa + ya * ya + za * za > 0.0 && wgf$deny(Cause.unknown())) {
            ci.cancel();
        }
    }

    /**
     * 把这次移除交给监听器。
     *
     * @param cause 破坏原因
     * @return 监听器拒绝时返回 {@code true}
     */
    @Unique
    private boolean wgf$deny(Cause cause) {
        return FabricEventRegistrar.denyRemoval((BlockAttachedEntity) (Object) this, cause);
    }
}
