package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 劫掠兽踩坏作物之前检查 {@code ravager-grief}。
 *
 * <p>普通作物和瓶子草都在各自的 {@code entityInside} 里破坏。被拒绝的作物留在原地。
 * 生物破坏规则关闭时，原版不会进入这次破坏。</p>
 */
@Mixin({CropBlock.class, PitcherCropBlock.class})
public class RavagerCropMixin {

    /**
     * 跳过被拒绝的作物。
     *
     * @param level 世界
     * @param pos 作物位置
     * @param drop 是否掉落物品
     * @param source 劫掠兽
     * @param original 原始破坏
     * @return 作物被破坏时返回 {@code true}
     */
    @WrapOperation(method = "entityInside", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;)Z"))
    private boolean wgf$guardCrop(ServerLevel level, BlockPos pos, boolean drop, Entity source,
                                  Operation<Boolean> original) {
        if (FabricWorldRules.denyRavagerGrief(level, pos)) {
            return false;
        }
        return original.call(level, pos, drop, source);
    }
}
