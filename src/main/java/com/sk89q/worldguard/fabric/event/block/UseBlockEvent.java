package com.sk89q.worldguard.fabric.event.block;

import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldguard.fabric.util.BlockRef;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldedit.world.block.BlockType;

import java.util.List;

/**
 * 方块被使用时触发。
 *
 * <p>目前唯一的来源是 {@code UseBlockCallback}，也就是玩家右键方块；踩踏耕地、
 * 海龟蛋之类没有单独回调的交互尚未接入。</p>
 */
public class UseBlockEvent extends AbstractBlockEvent {

    /**
     * 以一组方块创建事件。
     *
     * @param cause  原因链
     * @param world  世界
     * @param blocks 被使用的方块
     */
    public UseBlockEvent(Cause cause, World world, List<BlockRef> blocks) {
        super(cause, world, blocks);
    }

    /**
     * 以单个方块创建事件。
     *
     * @param cause 原因链
     * @param block 被使用的方块
     */
    public UseBlockEvent(Cause cause, BlockRef block) {
        super(cause, block);
    }

    /**
     * 以位置与方块类型创建事件。
     *
     * @param cause    原因链
     * @param location 方块位置
     * @param type     方块类型
     */
    public UseBlockEvent(Cause cause, Location location, BlockType type) {
        super(cause, location, type);
    }

}
