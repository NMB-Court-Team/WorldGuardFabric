package com.sk89q.worldguard.fabric.event.entity;

import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldguard.fabric.event.DelegateEvent;
import com.sk89q.worldedit.fabric.FabricAdapter;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.World;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * 一次针对单个实体或位置的抽象事件。
 *
 * <p>对应上游 {@code com.sk89q.worldguard.bukkit.event.entity.AbstractEntityEvent}。
 * 事件既可能绑定一个具体实体，也可能只绑定一个位置（例如生物生成前只知道
 * 生成点）。</p>
 */
abstract class AbstractEntityEvent extends DelegateEvent {

    private final Location target;
    @Nullable
    private final Entity entity;

    /**
     * 以实体创建事件，目标位置取实体当前位置。
     *
     * @param cause  原因链
     * @param entity 目标实体
     */
    protected AbstractEntityEvent(Cause cause, Entity entity) {
        super(cause);
        Objects.requireNonNull(entity, "entity");
        this.target = toLocation(entity);
        this.entity = entity;
    }

    /**
     * 以位置创建事件。
     *
     * @param cause  原因链
     * @param target 目标位置
     */
    protected AbstractEntityEvent(Cause cause, Location target) {
        super(cause);
        this.target = Objects.requireNonNull(target, "target");
        this.entity = null;
    }

    /**
     * 取得目标所在世界。
     *
     * @return 世界
     */
    public World getWorld() {
        return (World) target.getExtent();
    }

    /**
     * 取得目标位置。
     *
     * @return 位置
     */
    public Location getTarget() {
        return target;
    }

    /**
     * 取得目标实体。
     *
     * @return 实体，仅位置的事件返回 {@code null}
     */
    @Nullable
    public Entity getEntity() {
        return entity;
    }

    /**
     * 按目标位置过滤事件。
     *
     * @param predicate          判定函数，返回 {@code false} 表示不允许
     * @param cancelEventOnFalse 保留参数，与上游签名一致；判定失败总是取消事件
     * @return 事件是否已被取消
     */
    public boolean filter(Predicate<Location> predicate, boolean cancelEventOnFalse) {
        if (!isCancelled() && !predicate.test(getTarget())) {
            setCancelled(true);
        }
        return isCancelled();
    }

    /**
     * 把实体当前位置转换成 WorldEdit 位置。
     *
     * @param entity 实体
     * @return 位置
     */
    private static Location toLocation(Entity entity) {
        World world = FabricAdapter.get().fromNativeWorld(entity.level());
        return new Location(world, entity.getX(), entity.getY(), entity.getZ());
    }

}
