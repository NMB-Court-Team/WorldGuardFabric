package com.sk89q.worldguard.fabric.util;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldedit.world.block.BlockType;

import javax.annotation.Nonnull;
import java.util.Objects;

/**
 * 对世界中某个方块的轻量引用。
 *
 * <p>Bukkit 的 {@code Block} 对象把世界、坐标与方块类型绑在一起并且是可变视图；
 * Fabric 平台没有对应类型，因此这里提供一个不可变值对象。方块类型在事件发生
 * 时快照保存，避免事件处理期间方块被改写成别的类型。</p>
 */
public final class BlockRef {

    private final World world;
    private final BlockVector3 position;
    private final BlockType type;

    /**
     * 创建方块引用。
     *
     * @param world    所在世界
     * @param position 方块坐标
     * @param type     方块类型
     */
    public BlockRef(@Nonnull World world, @Nonnull BlockVector3 position, @Nonnull BlockType type) {
        this.world = Objects.requireNonNull(world, "world");
        this.position = Objects.requireNonNull(position, "position");
        this.type = Objects.requireNonNull(type, "type");
    }

    /**
     * 取得所在世界。
     *
     * @return 世界
     */
    public World getWorld() {
        return world;
    }

    /**
     * 取得方块坐标。
     *
     * @return 方块坐标
     */
    public BlockVector3 getPosition() {
        return position;
    }

    /**
     * 取得方块类型。
     *
     * @return 方块类型
     */
    public BlockType getType() {
        return type;
    }

    /**
     * 取得方块中心位置，用于区域查询。
     *
     * @return 中心位置
     */
    public Location getLocation() {
        return new Location(world, position.x() + 0.5, position.y() + 0.5, position.z() + 0.5);
    }

    /**
     * 取得方块最小角位置。
     *
     * @return 最小角位置
     */
    public Location getBlockLocation() {
        return new Location(world, position.x(), position.y(), position.z());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof BlockRef other)) {
            return false;
        }
        return world.equals(other.world)
                && position.equals(other.position)
                && type.equals(other.type);
    }

    @Override
    public int hashCode() {
        return Objects.hash(world, position, type);
    }

    @Override
    public String toString() {
        return "BlockRef(" + world.getName() + ", " + position + ", " + type.id() + ")";
    }

}
