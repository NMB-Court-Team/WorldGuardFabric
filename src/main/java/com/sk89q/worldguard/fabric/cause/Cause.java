package com.sk89q.worldguard.fabric.cause;

import com.sk89q.worldguard.fabric.internal.FabricMetadata;
import com.sk89q.worldguard.fabric.util.BlockRef;
import com.sk89q.worldedit.world.entity.EntityType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.Projectile;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 描述一次事件中被追溯出来的施动者链。
 *
 * <p>列表首元素是最初的发起者，后续元素依次被前一个元素控制。例如玩家射出的
 * 箭击中物品展示框时，玩家是发起者、箭是被控制的施动者。这样监听器就能用
 * 「谁该为这次改动负责」来查询区域权限，而不是只看直接接触方块的实体。</p>
 *
 * <p>本类对应上游 {@code com.sk89q.worldguard.bukkit.cause.Cause}，把 Bukkit
 * 的实体类型换成 Minecraft 类型。上游依赖 Paper 的 {@code getOrigin()} 来还原
 * 下落方块与 TNT 的出处；这里 TNT 与载具改用原版自带的字段（TNT 的主人、载具的
 * 乘客）展开，下落方块没有对应接口，遇到时只能停在方块本身。</p>
 */
public final class Cause {

    private static final String CAUSE_KEY = "worldguard.cause";
    private static final Cause UNKNOWN = new Cause(Collections.emptyList(), false);

    private final List<Object> causes;
    private final boolean indirect;

    private Cause(List<Object> causes, boolean indirect) {
        this.causes = causes;
        this.indirect = indirect;
    }

    /**
     * 原因链是否属于间接原因。
     *
     * <p>间接原因（例如被驯服生物的主人、生物的目标）通常不向根因发送拒绝提示。</p>
     *
     * @return 是否间接
     */
    public boolean isIndirect() {
        return indirect;
    }

    /**
     * 原因链是否已知。
     *
     * <p>根因为空、或根因是一个没有主人信息的被驯服生物、TNT、载具时返回
     * {@code false}。</p>
     *
     * @return 是否已知
     */
    public boolean isKnown() {
        Object root = getRootCause();
        if (root == null) {
            return false;
        }
        if (root instanceof TamableAnimal tameable && tameable.isTame()) {
            return false;
        }
        return !(root instanceof PrimedTnt) && !(root instanceof Entity entity && entity.isVehicle());
    }

    /**
     * 取得根因。
     *
     * @return 根因，可能为 {@code null}
     */
    @Nullable
    public Object getRootCause() {
        return causes.isEmpty() ? null : causes.get(0);
    }

    /**
     * 取得链中第一个玩家。
     *
     * @return 玩家，可能为 {@code null}
     */
    @Nullable
    public ServerPlayer getFirstPlayer() {
        for (Object object : causes) {
            if (object instanceof ServerPlayer player) {
                return player;
            }
        }
        return null;
    }

    /**
     * 取得链中第一个实体。
     *
     * @return 实体，可能为 {@code null}
     */
    @Nullable
    public Entity getFirstEntity() {
        for (Object object : causes) {
            if (object instanceof Entity entity) {
                return entity;
            }
        }
        return null;
    }

    /**
     * 取得链中第一个非玩家实体。
     *
     * @return 实体，可能为 {@code null}
     */
    @Nullable
    public Entity getFirstNonPlayerEntity() {
        for (Object object : causes) {
            if (object instanceof Entity entity && !(object instanceof ServerPlayer)) {
                return entity;
            }
        }
        return null;
    }

    /**
     * 取得链中第一个方块。
     *
     * @return 方块引用，可能为 {@code null}
     */
    @Nullable
    public BlockRef getFirstBlock() {
        for (Object object : causes) {
            if (object instanceof BlockRef block) {
                return block;
            }
        }
        return null;
    }

    /**
     * 查找链中第一个匹配给定类型的实体。
     *
     * @param types 期望的类型
     * @return 命中的类型，没有命中返回 {@code null}
     */
    @Nullable
    public EntityType find(EntityType... types) {
        for (Object object : causes) {
            if (!(object instanceof Entity entity)) {
                continue;
            }
            EntityType actual = typeOf(entity);
            for (EntityType type : types) {
                if (actual != null && actual.equals(type)) {
                    return type;
                }
            }
        }
        return null;
    }

    @Override
    public String toString() {
        StringBuilder builder = new StringBuilder();
        for (Object object : causes) {
            if (builder.length() > 0) {
                builder.append(" | ");
            }
            builder.append(object);
        }
        return builder.toString();
    }

    /**
     * 以给定对象作为原因链创建实例，靠前的对象是最初的发起者。
     *
     * @param cause 原因对象数组，允许为空
     * @return 原因链
     */
    public static Cause create(@Nullable Object... cause) {
        if (cause == null) {
            return UNKNOWN;
        }
        Builder builder = new Builder(cause.length);
        builder.addAll(cause);
        return builder.build();
    }

    /**
     * 优先使用造成伤害的实体，只有直接来源时从弹射物等实体追溯操作者。
     */
    public static Cause fromDamageSource(DamageSource source) {
        Entity attacker = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
        return attacker != null ? create(attacker) : unknown();
    }

    /**
     * 创建表示「原因未知」的实例。
     *
     * @return 未知原因
     */
    public static Cause unknown() {
        return UNKNOWN;
    }

    /**
     * 为一个实体记录父级原因。
     *
     * <p>用于跨越多个游戏刻的事件（例如点燃的 TNT 在几秒后才爆炸）。</p>
     *
     * @param target 实体
     * @param parent 父级原因
     */
    public static void trackParentCause(Entity target, Object parent) {
        FabricMetadata.put(target, CAUSE_KEY, parent);
    }

    /**
     * 清除实体的父级原因。
     *
     * @param target 实体
     */
    public static void untrackParentCause(Entity target) {
        FabricMetadata.remove(target, CAUSE_KEY);
    }

    /**
     * 把 Minecraft 实体转换成 WorldEdit 的实体类型。
     *
     * @param entity 实体
     * @return 实体类型，无法转换时返回 {@code null}
     */
    @Nullable
    private static EntityType typeOf(Entity entity) {
        return EntityType.REGISTRY.get(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
    }

    /**
     * 原因链构建器。
     */
    private static final class Builder {

        private final List<Object> causes;
        private final Set<Object> seen = new HashSet<>();
        private boolean indirect;

        private Builder(int expectedSize) {
            this.causes = new ArrayList<>(expectedSize);
        }

        private void addAll(@Nullable Object... elements) {
            if (elements == null) {
                return;
            }
            for (Object element : elements) {
                if (element == null || seen.contains(element)) {
                    continue;
                }
                seen.add(element);

                if (element instanceof PrimedTnt tnt) {
                    addAll(tnt.getOwner());
                } else if (element instanceof Projectile projectile) {
                    addAll(projectile.getOwner());
                } else if (element instanceof AreaEffectCloud cloud) {
                    indirect = true;
                    addAll(cloud.getOwner());
                } else if (element instanceof TamableAnimal tameable) {
                    indirect = true;
                    addAll(resolveOwner(tameable));
                } else if (element instanceof Creeper creeper) {
                    indirect = true;
                    addAll(creeper.getTarget(), creeper.getLastHurtByMob());
                } else if (element instanceof Mob mob) {
                    indirect = true;
                    addAll(mob.getTarget());
                } else if (element instanceof LightningBolt bolt) {
                    indirect = true;
                    addAll(bolt.getCause());
                } else if (element instanceof Entity entity && entity.isVehicle()) {
                    entity.getPassengers().forEach(this::addAll);
                }

                // 手动记录的父级原因要排在当前对象之前，保证根因仍在最前。
                Object source = element;
                int index = causes.size();
                while (source instanceof Entity entity) {
                    source = FabricMetadata.getIfPresent(entity, CAUSE_KEY, Object.class);
                    if (source != null) {
                        causes.add(index, source);
                        seen.add(source);
                    }
                }

                causes.add(element);
            }
        }

        /**
         * 解析被驯服生物的主人。
         *
         * @param tameable 被驯服生物
         * @return 主人实体，离线或不存在时返回 {@code null}
         */
        @Nullable
        private static LivingEntity resolveOwner(TamableAnimal tameable) {
            return EntityReference.getLivingEntity(tameable.getOwnerReference(), tameable.level());
        }

        private Cause build() {
            return new Cause(causes, indirect);
        }

    }

}
