package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * {@code weather.disable-villager-witchification} 为 {@code true} 时，村民被雷劈后不变成女巫。
 *
 * <p>转化被跳过时仍走原来的雷击伤害。与区域开关无关。</p>
 */
@Mixin(Villager.class)
public class VillagerZapMixin {

    /**
     * 配置要求时不转化，返回 {@code null} 让原版改走雷击伤害。
     *
     * @param villager 这名村民
     * @param type 目标实体类型
     * @param params 转化参数
     * @param afterConversion 转化后的收尾
     * @param original 原始转化
     * @return 转化出的生物；被拒绝时为 {@code null}
     */
    @WrapOperation(method = "thunderHit", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/npc/villager/Villager;convertTo(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/entity/ConversionParams;Lnet/minecraft/world/entity/ConversionParams$AfterConversion;)Lnet/minecraft/world/entity/Mob;"))
    private Mob wgf$guardZap(Villager villager, EntityType<?> type, ConversionParams params,
                             ConversionParams.AfterConversion<?> afterConversion, Operation<Mob> original) {
        if (villager.level() instanceof ServerLevel level && FabricWorldRules.denyVillagerZap(level)) {
            return null;
        }
        return original.call(villager, type, params, afterConversion);
    }
}
