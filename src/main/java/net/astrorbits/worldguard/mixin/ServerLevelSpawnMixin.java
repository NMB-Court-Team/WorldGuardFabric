package net.astrorbits.worldguard.mixin;

import net.astrorbits.worldguard.event.FabricEventRegistrar;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 实体加入服务端世界时派发生成事件。
 *
 * <p>加入失败时实体不会进入世界。已经随区块载入的实体不经过这里。
 * 生成原因为维度传送时，在派发监听器之前放行。</p>
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelSpawnMixin {

    /**
     * 加入世界前询问生成监听器。
     *
     * @param entity 即将加入的实体
     * @param cir    返回值回调
     */
    @Inject(method = "addEntity", at = @At("HEAD"), cancellable = true)
    private void wgf$guardSpawn(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (FabricEventRegistrar.denyFreshEntity(entity)) {
            entity.discard();
            cir.setReturnValue(false);
        }
    }
}
