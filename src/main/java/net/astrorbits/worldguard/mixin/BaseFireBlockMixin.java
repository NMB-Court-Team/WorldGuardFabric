package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 下界传送门的形成维度。
 *
 * <p>{@code physics.allow-portal-anywhere} 为 {@code true} 时，点火和放置火焰
 * 不再要求世界是主世界或下界，合格的黑曜石框仍要原版认得出。
 * 为 {@code false} 时仍只在主世界和下界形成。</p>
 */
@Mixin(BaseFireBlock.class)
public abstract class BaseFireBlockMixin {

    /**
     * 火放下来时，配置允许任意维度就跳过原版的维度判断。
     *
     * @param level 火焰所在世界
     * @param original 原版维度判断
     * @return 可以尝试形成传送门时返回 {@code true}
     */
    @WrapOperation(method = "onPlace", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/BaseFireBlock;inPortalDimension(Lnet/minecraft/world/level/Level;)Z"))
    private boolean wgf$allowPortalOnPlace(Level level, Operation<Boolean> original) {
        return wgf$allow(level, original);
    }

    /**
     * 判断这一格能不能当传送门时，配置允许任意维度就跳过原版的维度判断。
     *
     * @param level 火焰所在世界
     * @param original 原版维度判断
     * @return 可以尝试形成传送门时返回 {@code true}
     */
    @WrapOperation(method = "isPortal", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/BaseFireBlock;inPortalDimension(Lnet/minecraft/world/level/Level;)Z"))
    private static boolean wgf$allowPortalShape(Level level, Operation<Boolean> original) {
        return wgf$allow(level, original);
    }

    /**
     * {@code physics.allow-portal-anywhere} 为 {@code true} 时不再限制维度。
     *
     * @param level 火焰所在世界
     * @param original 原版维度判断
     * @return 可以尝试形成传送门时返回 {@code true}
     */
    @Unique
    private static boolean wgf$allow(Level level, Operation<Boolean> original) {
        if (FabricWorldRules.allowPortalAnywhere(level)) {
            return true;
        }
        return original.call(level);
    }
}
