package com.sk89q.worldguard.fabric;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;

import javax.annotation.Nullable;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;

/**
 * 记住实体创建时的生成原因，供随后加入世界时读取。
 *
 * <p>原版只在 {@code EntityType.create} 的参数里携带原因，加入世界时不再附带。
 * 服务端在编号分配前就按对象身份记下原因，留到 {@code ServerLevel.addEntity}，读取后立即移除。
 * 客户端不使用这份记录，因此直接忽略。
 * 实体若从未加入世界，弱引用会随实体被回收而消失。</p>
 */
public final class FabricSpawnReasons {

    private static final ReferenceQueue<Entity> QUEUE = new ReferenceQueue<>();
    private static final Map<IdentityKey, EntitySpawnReason> REASONS = new HashMap<>();

    private FabricSpawnReasons() {
    }

    /**
     * 记下刚创建的实体的生成原因。
     *
     * <p>客户端实体、空实体和空原因不记录。调用不读取实体编号。</p>
     *
     * @param entity 刚创建、尚未加入世界的实体
     * @param reason 创建时传入的原因
     */
    public static void remember(@Nullable Entity entity, @Nullable EntitySpawnReason reason) {
        if (entity == null || reason == null || entity.level().isClientSide()) {
            return;
        }
        synchronized (REASONS) {
            expunge();
            REASONS.put(new IdentityKey(entity), reason);
        }
    }

    /**
     * 取走并清除实体的生成原因。
     *
     * @param entity 即将加入世界的实体
     * @return 创建时的原因；没有记录时为 {@code null}
     */
    @Nullable
    public static EntitySpawnReason take(@Nullable Entity entity) {
        if (entity == null || entity.level().isClientSide()) {
            return null;
        }
        synchronized (REASONS) {
            expunge();
            return REASONS.remove(new IdentityKey(entity));
        }
    }

    private static void expunge() {
        IdentityKey cleared;
        while ((cleared = (IdentityKey) QUEUE.poll()) != null) {
            REASONS.remove(cleared);
        }
    }

    /**
     * 以对象身份比较实体的弱引用键。
     *
     * <p>不调用实体的 {@code hashCode()}，因为实体在加入世界前没有编号。</p>
     */
    private static final class IdentityKey extends WeakReference<Entity> {

        private final int hash;

        private IdentityKey(Entity entity) {
            super(entity, QUEUE);
            this.hash = System.identityHashCode(entity);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof IdentityKey key)) {
                return false;
            }
            Entity self = get();
            return self != null && self == key.get();
        }
    }
}
