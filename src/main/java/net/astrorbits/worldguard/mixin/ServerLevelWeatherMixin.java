package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 接管原版天气推进，用于世界配置里的天气规则。
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelWeatherMixin {

    /**
     * 在世界配置要求接管天气时跳过原版推进。
     *
     * @param ci 回调信息
     */
    @Inject(method = "advanceWeatherCycle", at = @At("HEAD"), cancellable = true)
    private void wgf$applyWeatherRules(CallbackInfo ci) {
        if (FabricWorldRules.applyWeatherRules((ServerLevel) (Object) this)) {
            ci.cancel();
        }
    }
}
