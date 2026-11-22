package com.sk89q.worldguard.fabric.event.block;

import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldguard.fabric.event.BulkEvent;
import com.sk89q.worldguard.fabric.event.DelegateEvent;
import com.sk89q.worldguard.fabric.event.EventResult;
import com.sk89q.worldguard.fabric.util.BlockRef;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldedit.world.block.BlockType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * 一次影响一个或多个方块的抽象事件。
 *
 * <p>对应上游 {@code com.sk89q.worldguard.bukkit.event.block.AbstractBlockEvent}。
 * 过滤器按方块位置逐个判定：快速失败模式下一个方块被拒绝就取消整个事件并清空
 * 列表，否则只把被拒绝的方块从列表里移除。批量事件在列表为空时结果为
 * {@link EventResult#DENY}，但显式结果保持不变。</p>
 */
abstract class AbstractBlockEvent extends DelegateEvent implements BulkEvent {

    private final World world;
    private final List<BlockRef> blocks;
    private final BlockType effectiveType;

    /**
     * 以一组方块创建事件。
     *
     * @param cause  原因链
     * @param world  世界
     * @param blocks 受影响的方块，不能为空
     */
    protected AbstractBlockEvent(Cause cause, World world, List<BlockRef> blocks) {
        super(cause);
        Objects.requireNonNull(world, "world");
        if (blocks.isEmpty()) {
            throw new IllegalArgumentException("blocks cannot be empty");
        }
        this.world = world;
        this.blocks = new ArrayList<>(blocks);
        this.effectiveType = blocks.get(0).getType();
    }

    /**
     * 以单个方块创建事件。
     *
     * @param cause 原因链
     * @param block 方块
     */
    protected AbstractBlockEvent(Cause cause, BlockRef block) {
        this(cause, block.getWorld(), List.of(block));
    }

    /**
     * 以位置与方块类型创建事件。
     *
     * @param cause    原因链
     * @param location 方块位置
     * @param type     方块类型
     */
    protected AbstractBlockEvent(Cause cause, Location location, BlockType type) {
        this(cause,
                (World) Objects.requireNonNull(location.getExtent(), "location extent"),
                List.of(new BlockRef((World) location.getExtent(),
                        BlockVector3.at(location.getBlockX(), location.getBlockY(), location.getBlockZ()),
                        type)));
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
     * 取得受影响的方块列表。
     *
     * <p>返回的是内部可变列表，过滤器会直接修改它。</p>
     *
     * @return 方块列表
     */
    public List<BlockRef> getBlocks() {
        return blocks;
    }

    /**
     * 取得事件的有效方块类型。
     *
     * <p>放置事件里这是「将要被放置的方块」，破坏事件里是「被破坏的方块」。</p>
     *
     * @return 方块类型
     */
    public BlockType getEffectiveType() {
        return effectiveType;
    }

    /**
     * 按位置过滤方块。
     *
     * @param predicate          判定函数，返回 {@code false} 表示不允许
     * @param cancelEventOnFalse 为 {@code true} 时，一旦有方块不通过就取消整个
     *                           事件并清空列表；为 {@code false} 时只移除该方块
     * @return 事件是否已被取消
     */
    public boolean filter(Predicate<Location> predicate, boolean cancelEventOnFalse) {
        if (!isCancelled()) {
            Iterator<BlockRef> iterator = blocks.iterator();
            while (iterator.hasNext()) {
                BlockRef block = iterator.next();
                if (!predicate.test(block.getBlockLocation())) {
                    if (cancelEventOnFalse) {
                        blocks.clear();
                        setCancelled(true);
                        break;
                    }
                    iterator.remove();
                }
            }
        }
        return isCancelled();
    }

    /**
     * 按位置过滤方块，被拒绝的方块只从列表里移除。
     *
     * @param predicate 判定函数
     * @return 事件是否已被取消
     */
    public boolean filter(Predicate<Location> predicate) {
        return filter(predicate, false);
    }

    @Override
    public EventResult getResult() {
        return blocks.isEmpty() ? EventResult.DENY : super.getResult();
    }

    @Override
    public EventResult getExplicitResult() {
        return super.getResult();
    }

    /**
     * 取得第一个方块，用于取位置。
     *
     * @return 方块，列表为空时返回 {@code null}
     */
    @Nullable
    protected BlockRef getFirstBlock() {
        return blocks.isEmpty() ? null : blocks.get(0);
    }

}
