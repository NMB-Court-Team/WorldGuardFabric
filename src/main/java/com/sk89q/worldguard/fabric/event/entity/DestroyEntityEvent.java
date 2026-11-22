package com.sk89q.worldguard.fabric.event.entity;

import com.sk89q.worldguard.fabric.cause.Cause;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nonnull;
import java.util.Objects;

/**
 * 实体被移除时触发。
 */
public class DestroyEntityEvent extends AbstractEntityEvent {

    /**
     * 创建事件。
     *
     * @param cause  原因链
     * @param target 被移除的实体
     */
    public DestroyEntityEvent(Cause cause, Entity target) {
        super(cause, Objects.requireNonNull(target, "target"));
    }

    @Override
    @Nonnull
    public Entity getEntity() {
        return Objects.requireNonNull(super.getEntity(), "entity");
    }

}
