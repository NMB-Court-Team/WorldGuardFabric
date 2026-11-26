package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截火焰烧毁邻接方块，以及向周围放置新火。
 */
@Mixin(FireBlock.class)
public abstract class FireBlockMixin {

    /**
     * 在邻接方块被烧毁或换成火之前检查。
     *
     * <p>{@code /stopfire}、暂停、全关蔓延、方块名单和 {@code fire-spread} 都在同一次判定里。
     * 火自身变老和被雨熄灭不经过这里。周围新出现的火由 {@link #wgf$denySpreadFire} 处理。</p>
     *
     * @param level 世界
     * @param pos 将被烧毁或换成火的方块
     * @param chance 随机阈值
     * @param random 随机源
     * @param age 火焰年龄
     * @param ci 回调信息
     */
    @Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
    private void wgf$denyFireSpread(Level level, BlockPos pos, int chance, RandomSource random, int age, CallbackInfo ci) {
        if (FabricWorldRules.denyFireSpread(level, pos)) {
            ci.cancel();
        }
    }

    /**
     * 取消这次向周围放置的新火。
     *
     * <p>只包住 {@code tick} 里按点燃概率放置新火的那次 {@code setBlock}。
     * 同一方法里给自己增加年龄的写入不经过这里。</p>
     *
     * @param level 火焰所在世界
     * @param pos 准备着火的位置
     * @param blockState 将要放置的火
     * @param updateFlags 方块更新标记
     * @param original 原版放置
     * @return 原版放置结果；被拒绝时返回 {@code false}
     */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z",
            ordinal = 1))
    private boolean wgf$denySpreadFire(ServerLevel level, BlockPos pos, BlockState blockState, int updateFlags,
                                       Operation<Boolean> original) {
        if (FabricWorldRules.denyFireSpread(level, pos)) {
            return false;
        }
        return original.call(level, pos, blockState, updateFlags);
    }
}
