package com.sk89q.worldguard.fabric.event.entity;

import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.entity.EntityType;
import net.minecraft.world.entity.Entity;

import java.util.Objects;

/**
 * 实体生成时触发。
 *
 * <p>生成前实体可能还不存在，因此事件可以只携带位置与实体类型；此时
 * {@link #getEffectiveType()} 就是即将生成的类型。</p>
 */
public class SpawnEntityEvent extends AbstractEntityEvent {

    private final EntityType effectiveType;

    /**
     * 以已存在的实体创建事件。
     *
     * @param cause  原因链
     * @param target 已生成的实体
     */
    public SpawnEntityEvent(Cause cause, Entity target) {
        super(cause, Objects.requireNonNull(target, "target"));
        this.effectiveType = Objects.requireNonNull(EntityType.REGISTRY.get(
                net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).toString()),
                "entity type");
    }

    /**
     * 以生成位置与实体类型创建事件。
     *
     * @param cause    原因链
     * @param location 生成位置
     * @param type     即将生成的实体类型
     */
    public SpawnEntityEvent(Cause cause, Location location, EntityType type) {
        super(cause, location);
        this.effectiveType = Objects.requireNonNull(type, "type");
    }

    /**
     * 取得实际要生成的实体类型。
     *
     * @return 实体类型
     */
    public EntityType getEffectiveType() {
        return effectiveType;
    }

}
