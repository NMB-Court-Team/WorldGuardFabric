package com.sk89q.worldguard.fabric.event.entity;

import com.sk89q.worldguard.fabric.cause.Cause;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nonnull;
import java.util.Objects;

/**
 * 实体被使用时触发（右键交互、骑乘以外的交互）。
 */
public class UseEntityEvent extends AbstractEntityEvent {

    private final InteractionHand hand;

    /**
     * 创建事件。
     *
     * @param cause  原因链
     * @param target 被使用的实体
     */
    public UseEntityEvent(Cause cause, Entity target) {
        this(cause, target, InteractionHand.MAIN_HAND);
    }

    public UseEntityEvent(Cause cause, Entity target, InteractionHand hand) {
        super(cause, Objects.requireNonNull(target, "target"));
        this.hand = Objects.requireNonNull(hand, "hand");
    }

    /** 实际交互用手。未指定手的权限查询按主手处理。 */
    public InteractionHand getHand() {
        return hand;
    }

    @Override
    @Nonnull
    public Entity getEntity() {
        return Objects.requireNonNull(super.getEntity(), "entity");
    }

}
