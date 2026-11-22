package com.sk89q.worldguard.fabric.event.block;

import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldguard.fabric.util.BlockRef;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldedit.world.block.BlockType;

import java.util.List;

/**
 * 方块被放置时触发。
 *
 * <p>{@link #getEffectiveType()} 是即将被放上去的方块类型，而不是原来占据
 * 该位置的方块类型。</p>
 */
public class PlaceBlockEvent extends AbstractBlockEvent {

    /**
     * 以一组方块创建事件。
     *
     * @param cause  原因链
     * @param world  世界
     * @param blocks 即将被放置的方块
     */
    public PlaceBlockEvent(Cause cause, World world, List<BlockRef> blocks) {
        super(cause, world, blocks);
    }

    /**
     * 以单个方块创建事件。
     *
     * @param cause 原因链
     * @param block 即将被放置的方块
     */
    public PlaceBlockEvent(Cause cause, BlockRef block) {
        super(cause, block);
    }

    /**
     * 以位置与方块类型创建事件。
     *
     * @param cause    原因链
     * @param location 方块位置
     * @param type     即将被放置的方块类型
     */
    public PlaceBlockEvent(Cause cause, Location location, BlockType type) {
        super(cause, location, type);
    }

}
