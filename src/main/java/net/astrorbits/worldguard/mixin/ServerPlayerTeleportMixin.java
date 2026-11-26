package net.astrorbits.worldguard.mixin;

import net.astrorbits.worldguard.move.FabricMoveBridge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 把玩家传送交给会话的移动测试。
 *
 * <p>{@code teleport(TeleportTransition)} 覆盖末影珍珠、下界传送门、末地传送门、末地折跃门，以及 {@code /tp} 这类命令。
 * {@code teleportTo(double, double, double)} 覆盖紫颂果的随机落点。
 * 两者都在改坐标之前询问 {@link FabricMoveBridge#deniesOutgoingTeleport}。
 * 返回需要取消时，这次传送不发生，玩家留在原地。重生不经过这两个方法。</p>
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerTeleportMixin {

    /**
     * 取消被会话拒绝的传送过渡。
     *
     * @param transition 目的地和落地后动作
     * @param cir 返回值回调；取消时返回 {@code null}
     */
    @Inject(method = "teleport", at = @At("HEAD"), cancellable = true)
    private void wgf$guardTeleport(TeleportTransition transition, CallbackInfoReturnable<ServerPlayer> cir) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        Vec3 position = transition.position();
        if (FabricMoveBridge.deniesOutgoingTeleport(player, transition.newLevel(), position.x(), position.y(), position.z())) {
            cir.setReturnValue(null);
        }
    }

    /**
     * 取消被会话拒绝的同维度坐标传送。
     *
     * @param x 目的地坐标
     * @param y 目的地坐标
     * @param z 目的地坐标
     * @param ci 取消回调
     */
    @Inject(method = "teleportTo(DDD)V", at = @At("HEAD"), cancellable = true)
    private void wgf$guardDirectTeleport(double x, double y, double z, CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (player.level() instanceof ServerLevel level
                && FabricMoveBridge.deniesOutgoingTeleport(player, level, x, y, z)) {
            ci.cancel();
        }
    }
}
