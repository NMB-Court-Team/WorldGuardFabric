package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 在经验球生成时应用 {@code exp-drops} 和 {@code protection.disable-xp-orb-drops}。
 *
 * <p>取消这次发放后，既不会出现新的经验球，也不会把数量并进附近已有的经验球。
 * 已经存在的经验球仍可被拾取。</p>
 */
@Mixin(ExperienceOrb.class)
public abstract class ExperienceOrbSpawnMixin {

    /**
     * 发放经验前按位置决定是否跳过。
     *
     * @param level          服务端世界
     * @param pos            发放位置
     * @param roughDirection 经验球飞出的大致方向
     * @param amount         本次发放的经验值
     * @param ci             回调
     */
    @Inject(method = "awardWithDirection", at = @At("HEAD"), cancellable = true)
    private static void wgf$denyOrbSpawn(ServerLevel level, Vec3 pos, Vec3 roughDirection, int amount, CallbackInfo ci) {
        if (FabricWorldRules.denyExpSpawn(level, BlockPos.containing(pos))) {
            ci.cancel();
        }
    }
}
