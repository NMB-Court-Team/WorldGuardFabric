package com.sk89q.worldguard.fabric.event.entity;

import com.sk89q.worldguard.fabric.cause.Cause;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nonnull;
import java.util.Objects;

/**
 * 实体受到伤害时触发。
 */
public class DamageEntityEvent extends AbstractEntityEvent {

    /**
     * 创建事件。
     *
     * @param cause  原因链
     * @param target 受伤的实体
     */
    public DamageEntityEvent(Cause cause, Entity target) {
        super(cause, Objects.requireNonNull(target, "target"));
    }

    @Override
    @Nonnull
    public Entity getEntity() {
        return Objects.requireNonNull(super.getEntity(), "entity");
    }

}
