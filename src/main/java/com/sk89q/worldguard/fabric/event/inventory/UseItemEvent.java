package com.sk89q.worldguard.fabric.event.inventory;

import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldguard.fabric.event.DelegateEvent;
import com.sk89q.worldedit.world.World;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

/**
 * 物品被使用时触发。
 *
 * <p>只覆盖「物品本身被使用」的场景（例如使用打火石、末影珍珠），方块交互由
 * {@link com.sk89q.worldguard.fabric.event.block.UseBlockEvent} 描述。</p>
 *
 * <p>目前还没有生产者：物品使用规则（{@code USE} 与黑名单的物品分支）会随之后的
 * 阶段接入，届时由物品使用回调构造该事件。</p>
 */
public class UseItemEvent extends DelegateEvent {

    private final World world;
    private final ItemStack itemStack;

    /**
     * 创建事件。
     *
     * @param cause     原因链
     * @param world     使用发生所在的世界
     * @param itemStack 被使用的物品
     */
    public UseItemEvent(Cause cause, World world, ItemStack itemStack) {
        super(cause);
        this.world = Objects.requireNonNull(world, "world");
        this.itemStack = Objects.requireNonNull(itemStack, "itemStack");
    }

    /**
     * 取得世界。
     *
     * @return 世界
     */
    public World getWorld() {
        return world;
    }

    /**
     * 取得被使用的物品。
     *
     * @return 物品堆
     */
    public ItemStack getItemStack() {
        return itemStack;
    }

}
