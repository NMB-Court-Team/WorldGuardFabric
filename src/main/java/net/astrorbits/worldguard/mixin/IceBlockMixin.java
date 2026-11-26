package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FrostedIceBlock;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 为冰块融化接入区域标志 {@code ice-melt} 与世界配置 {@code dynamics.disable-ice-melting}。
 *
 * <p>霜冰化成水时额外看 {@code frosted-ice-melt}。年龄增加不经过 {@code melt}。
 * 普通冰和霜冰只要 {@code ice-melt} 要求拒绝，都不化成水。</p>
 */
@Mixin(IceBlock.class)
public class IceBlockMixin {

    @Inject(method = "melt", at = @At("HEAD"), cancellable = true)
    private void wgf$checkMelt(BlockState state, Level level, BlockPos pos, CallbackInfo ci) {
        if (state.getBlock() instanceof FrostedIceBlock && FabricWorldRules.denyFrostedIceMelt(level, pos)) {
            ci.cancel();
            return;
        }
        if (FabricWorldRules.denyIceMelt(level, pos)) {
            ci.cancel();
        }
    }
}
