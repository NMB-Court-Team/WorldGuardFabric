package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 为冰块融化接入区域 flag {@code ice-melt} 与世界配置 {@code dynamics.disable-ice-melting}。
 *
 * <p>融化最终都走 {@code melt}，取消它即可。</p>
 */
@Mixin(IceBlock.class)
public class IceBlockMixin {

    @Inject(method = "melt", at = @At("HEAD"), cancellable = true)
    private void wgf$checkMelt(BlockState state, Level level, BlockPos pos, CallbackInfo ci) {
        if (FabricWorldRules.denyIceMelt(level, pos)) {
            ci.cancel();
        }
    }
}
