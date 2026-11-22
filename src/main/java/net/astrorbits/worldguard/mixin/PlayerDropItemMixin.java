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
 * <p>返回 {@code null} 表示这次丢弃没有生成实体，等价于上游把
 * {@code PlayerDropItemEvent} 标记为取消。注入的是两参数的
 * {@code Player#drop(ItemStack, boolean)}。创造模式等调用点不检查返回值，物品留在
 * 背包里；容器界面丢弃光标栈、合成剩余物与背包满溢出的调用点会在返回后清空来源，
 * 这些物品会被丢弃而不是保留。通过 {@code ServerPlayer#drop(boolean)} 丢弃快捷栏
 * 物品的路径不经过这里。</p>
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
