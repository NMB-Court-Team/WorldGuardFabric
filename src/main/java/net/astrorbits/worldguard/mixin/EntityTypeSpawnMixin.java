package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.FabricSpawnReasons;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 记住实体创建时的生成原因。
 *
 * <p>原因只出现在创建参数里。实体随后加入世界时，用这里记下的原因区分
 * 自然生成、刷怪笼、指令和区块加载。</p>
 */
@Mixin(EntityType.class)
public abstract class EntityTypeSpawnMixin {

    /**
     * 创建成功后记下生成原因。
     *
     * @param level   世界
     * @param request 创建请求，其中包含生成原因
     * @param cir     返回值回调
     */
    @Inject(method = "create(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnRequest;)Lnet/minecraft/world/entity/Entity;",
            at = @At("RETURN"))
    private void wgf$rememberSpawnReason(Level level, EntitySpawnRequest request, CallbackInfoReturnable<Entity> cir) {
        Entity created = cir.getReturnValue();
        if (created != null && request != null) {
            FabricSpawnReasons.remember(created, request.reason());
        }
    }
}
