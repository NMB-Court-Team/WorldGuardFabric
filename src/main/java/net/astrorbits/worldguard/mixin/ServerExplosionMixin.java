package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.FabricProtectionChecks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 按爆炸来源拦截破块、引火和实体伤害。
 *
 * <p>{@code explode} 先伤害实体，再按是否破块调用 {@code interactWithBlocks}，
 * 最后在着火时调用 {@code createFire}。两处都使用同一份方块列表。
 * 「不产生爆炸」的配置在 {@code explode} 开头取消整次爆炸。实体伤害在
 * {@code hurtEntities} 开头按爆炸 flag 决定是否跳过。破块和点火各自在方法
 * 开头过滤这份列表；不进入破块时，点火仍会先过滤再点燃。</p>
 */
@Mixin(ServerExplosion.class)
public abstract class ServerExplosionMixin {

    @Shadow
    @Final
    private ServerLevel level;

    @Shadow
    @Final
    private @Nullable Entity source;

    @Shadow
    @Final
    private Vec3 center;

    @Shadow
    private List<BlockPos> calculateExplodedPositions() {
        return List.of();
    }

    /**
     * 配置要求这次爆炸不发生时，直接结束，不再计算方块或伤害实体。
     *
     * @param cir 回调，取消时爆炸结果为 0
     */
    @Inject(method = "explode", at = @At("HEAD"), cancellable = true)
    private void wgf$cancelEntireExplosion(CallbackInfoReturnable<Integer> cir) {
        if (FabricProtectionChecks.cancelExplosionEntirely(this.level, this.source)) {
            cir.setReturnValue(0);
        }
    }

    /**
     * 按爆炸 flag 决定是否跳过实体伤害。
     *
     * <p>烟花的 {@code firework-damage} 为拒绝时，不看
     * {@code regions.explosion-flags-block-entity-damage} 也会跳过。其它来源还要该配置为 true。</p>
     *
     * @param ci 回调
     */
    @Inject(method = "hurtEntities", at = @At("HEAD"), cancellable = true)
    private void wgf$cancelExplosionDamage(CallbackInfo ci) {
        if (FabricProtectionChecks.cancelExplosionEntityDamage(
                this.level, this.source, this.center, this.calculateExplodedPositions())) {
            ci.cancel();
        }
    }

    /**
     * 过滤即将被爆炸破坏的方块。
     *
     * @param targetBlocks 待破坏方块列表
     * @param ci           回调
     */
    @Inject(method = "interactWithBlocks", at = @At("HEAD"))
    private void wgf$filterExplodedBlocks(List<BlockPos> targetBlocks, CallbackInfo ci) {
        FabricProtectionChecks.filterExplosionBlocks(this.level, this.source, targetBlocks);
    }

    /**
     * 过滤即将被点燃的方块。不破块的爆炸不会进入 {@code interactWithBlocks}，仍从这里过滤。
     *
     * @param targetBlocks 候选方块列表，与破块使用同一份
     * @param ci           回调
     */
    @Inject(method = "createFire", at = @At("HEAD"))
    private void wgf$filterFireBlocks(List<BlockPos> targetBlocks, CallbackInfo ci) {
        FabricProtectionChecks.filterExplosionBlocks(this.level, this.source, targetBlocks);
    }
}
