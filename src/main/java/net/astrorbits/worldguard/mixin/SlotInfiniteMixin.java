package net.astrorbits.worldguard.mixin;

import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 容器槽位写入时清掉无限堆叠。
 *
 * <p>只在 {@code protection.remove-infinite-stacks} 为 {@code true}，
 * 且槽位属于方块实体容器时，把数量大于最大堆叠的物品数量设为 0。
 * 数量小于等于 0 时原版已经视为空物品，这里不会再改。
 * 玩家背包和末影箱在玩家刻里另行清除。</p>
 */
@Mixin(Slot.class)
public abstract class SlotInfiniteMixin {

    @Shadow
    @Final
    public Container container;

    /**
     * 写入前把无限堆叠变成空物品。
     *
     * @param stack 将要放入槽位的物品
     * @param ci 回调信息
     */
    @Inject(method = "set", at = @At("HEAD"))
    private void wgf$stripInfinite(ItemStack stack, CallbackInfo ci) {
        if (!(this.container instanceof BlockEntity entity)) {
            return;
        }
        Level level = entity.getLevel();
        if (level != null && FabricWorldRules.stripInfiniteStack(level, stack)) {
            stack.setCount(0);
        }
    }
}
