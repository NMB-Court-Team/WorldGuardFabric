package com.sk89q.worldguard.fabric.event.entity;

import com.sk89q.worldguard.fabric.cause.Cause;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Objects;

/**
 * 实体受到伤害时触发。
 *
 * <p>伤害来源用来区分摔落、火焰、爆炸、生物攻击等类型。调试和权限查询
 * 可以不带来源，此时类型相关的配置与 flag 无法判断。</p>
 */
public class DamageEntityEvent extends AbstractEntityEvent {

    @Nullable
    private final DamageSource damageSource;

    /**
     * 创建不带伤害类型的事件。
     *
     * @param cause  原因链
     * @param target 受伤的实体
     */
    public DamageEntityEvent(Cause cause, Entity target) {
        this(cause, target, null);
    }

    /**
     * 创建带伤害类型的事件。
     *
     * @param cause        原因链
     * @param target       受伤的实体
     * @param damageSource 原版伤害来源，未知时为 {@code null}
     */
    public DamageEntityEvent(Cause cause, Entity target, @Nullable DamageSource damageSource) {
        super(cause, Objects.requireNonNull(target, "target"));
        this.damageSource = damageSource;
    }

    /**
     * 取得原版伤害来源。
     *
     * @return 伤害来源，未提供时为 {@code null}
     */
    @Nullable
    public DamageSource getDamageSource() {
        return damageSource;
    }

    @Override
    @Nonnull
    public Entity getEntity() {
        return Objects.requireNonNull(super.getEntity(), "entity");
    }

}
