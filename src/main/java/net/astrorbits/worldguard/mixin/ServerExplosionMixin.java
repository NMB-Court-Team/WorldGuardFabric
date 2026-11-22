package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.FabricProtectionChecks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 爆炸方块破坏拦截。
 *
 * <p>原版在 {@link ServerExplosion#interactWithBlocks(List)} 里对已经算好的方块列表
 * 逐个执行破坏与掉落，而 Fabric API 没有爆炸前事件，因此这里在方法开头把列表过滤
 * 一遍：被保护区拒绝的坐标直接从列表中移除，爆炸本身（对实体的伤害、音效、粒子）
 * 仍然照常进行。</p>
 */
@Mixin(ServerExplosion.class)
public abstract class ServerExplosionMixin {

    @Shadow
    @Final
    private ServerLevel level;

    @Shadow
    @Final
    private @Nullable Entity source;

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
}
