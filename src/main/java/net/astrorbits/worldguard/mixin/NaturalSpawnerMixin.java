package net.astrorbits.worldguard.mixin;

import net.astrorbits.worldguard.event.FabricEventRegistrar;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 自然刷怪在创建生物之前做生成检查。
 *
 * <p>原版确认位置合法之后、创建实体之前，把这次尝试交给生成前事件。
 * 监听器拒绝时位置视为不能生成，实体不会被创建。</p>
 */
@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMixin {

    /**
     * 位置通过原版检查后，再按区域与配置决定是否还允许生成。
     *
     * @param level                     服务端世界
     * @param mobCategory               生物分类
     * @param structureManager          结构管理器
     * @param generator                 区块生成器
     * @param currentSpawnData          本次准备生成的生物数据
     * @param pos                       生成位置
     * @param nearestPlayerDistanceSqr  与最近玩家距离的平方
     * @param cir                       返回值回调
     */
    @Inject(method = "isValidSpawnPostitionForType", at = @At("RETURN"), cancellable = true)
    private static void wgf$preNaturalSpawn(ServerLevel level, MobCategory mobCategory, StructureManager structureManager,
                                            ChunkGenerator generator, MobSpawnSettings.SpawnerData currentSpawnData,
                                            BlockPos.MutableBlockPos pos, double nearestPlayerDistanceSqr,
                                            CallbackInfoReturnable<Boolean> cir) {
        if (!Boolean.TRUE.equals(cir.getReturnValue())) {
            return;
        }
        EntityType<?> type = currentSpawnData.type();
        if (FabricEventRegistrar.denyPreNaturalSpawn(level, type, pos)) {
            cir.setReturnValue(false);
        }
    }
}
