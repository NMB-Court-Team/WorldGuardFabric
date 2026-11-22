package com.sk89q.worldguard.fabric.internal;

import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 挂在实体上的临时数据，替代 Bukkit 的元数据 API。
 *
 * <p>用途主要是记录「谁导致了这次事件」这类父子原因链。底层是同步包装的
 * {@link WeakHashMap}：实体被回收后条目会自动消失，不需要额外的清理逻辑。
 * 键使用实体对象的身份（{@link Object#equals} 默认实现），同一实体在不同
 * 事件之间共享同一份数据。</p>
 */
public final class FabricMetadata {

    private static final Map<Entity, Map<String, Object>> METADATA =
            Collections.synchronizedMap(new WeakHashMap<>());

    private FabricMetadata() {
    }

    /**
     * 读取实体上的数据。
     *
     * @param entity 实体
     * @param key    键
     * @param type   期望类型
     * @param <T>    期望类型
     * @return 已写入且类型匹配的值，否则 {@code null}
     */
    @Nullable
    public static <T> T getIfPresent(Entity entity, String key, Class<T> type) {
        synchronized (METADATA) {
            Map<String, Object> values = METADATA.get(entity);
            if (values == null) {
                return null;
            }
            Object value = values.get(key);
            return type.isInstance(value) ? type.cast(value) : null;
        }
    }

    /**
     * 写入实体数据。
     *
     * @param entity 实体
     * @param key    键
     * @param value  值
     */
    public static void put(Entity entity, String key, Object value) {
        synchronized (METADATA) {
            METADATA.computeIfAbsent(entity, ignored -> new java.util.HashMap<>()).put(key, value);
        }
    }

    /**
     * 删除实体数据。
     *
     * @param entity 实体
     * @param key    键
     */
    public static void remove(Entity entity, String key) {
        synchronized (METADATA) {
            Map<String, Object> values = METADATA.get(entity);
            if (values != null) {
                values.remove(key);
            }
        }
    }

}
