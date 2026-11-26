package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 为玩家丢弃物品接入区域 flag {@code item-drop}。
 *
 * <p>返回 {@code null} 表示这次丢弃没有生成实体。注入的是两参数的
 * {@code Player#drop(ItemStack, boolean)}，它再转去三参数版本。
 * 快捷栏丢弃走 {@code ServerPlayer#drop(boolean)}，在取出物品之前另行取消。
 * 容器界面丢弃光标栈、合成剩余物与背包满溢出的调用点会在返回后清空来源。
 * 这些物品被清掉，不会留在光标或槽位，也不会变成掉落物。</p>
 */
@Mixin(Player.class)
public class PlayerDropItemMixin {

    @Inject(method = "drop", at = @At("HEAD"), cancellable = true)
    private void wgf$checkDrop(ItemStack itemStack, boolean thrownFromHand,
                               CallbackInfoReturnable<ItemEntity> cir) {
        Player self = (Player) (Object) this;
        if (itemStack.isEmpty()) {
            return;
        }
        if (self.level() instanceof ServerLevel level && FabricWorldRules.denyItemDrop(level, self)) {
            cir.setReturnValue(null);
        }
    }
}
