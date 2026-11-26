package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * 世界配置关闭物品耐久时，不再增加损伤值。
 *
 * <p>{@code protection.item-durability} 默认为 {@code true}，此时不拦截。
 * 为 {@code false} 时，该世界内的 {@code hurtAndBreak} 和 {@code hurtWithoutBreaking}
 * 都不扣耐久。创造模式的无限材料仍由原版跳过。</p>
 */
@Mixin(ItemStack.class)
public abstract class ItemStackDurabilityMixin {

    /**
     * 配置要求保留耐久时，不执行这次损伤。
     *
     * @param amount 原版准备扣除的耐久
     * @param level 世界
     * @param player 造成这次损伤的玩家，可能没有
     * @param onBreak 物品损坏时的回调，取消时不会调用
     * @param ci 回调信息
     */
    @Inject(method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/level/ServerPlayer;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"), cancellable = true)
    private void wgf$keepDurability(int amount, ServerLevel level, @Nullable ServerPlayer player,
                                    Consumer<Item> onBreak, CallbackInfo ci) {
        if (FabricWorldRules.keepItemDurability(level)) {
            ci.cancel();
        }
    }

    /**
     * 配置要求保留耐久时，不执行这次不损坏的损伤。
     *
     * @param amount 原版准备扣除的耐久
     * @param player 持有物品的玩家
     * @param ci 回调信息
     */
    @Inject(method = "hurtWithoutBreaking", at = @At("HEAD"), cancellable = true)
    private void wgf$keepDurabilityWithoutBreaking(int amount, Player player, CallbackInfo ci) {
        if (player != null && FabricWorldRules.keepItemDurability(player.level())) {
            ci.cancel();
        }
    }
}
