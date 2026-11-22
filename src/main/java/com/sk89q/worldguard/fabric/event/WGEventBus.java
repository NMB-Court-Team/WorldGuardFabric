package com.sk89q.worldguard.fabric.event;

import javax.annotation.Nonnull;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 本模块内部事件的注册与分发中心。
 *
 * <p>与 Bukkit 的事件总线不同，这里没有事件优先级，也没有 {@code ignoreCancelled}
 * 之类的过滤：所有匹配的监听器按注册顺序依次执行，需要跳过已取消事件的监听器
 * 自行判断 {@link WGEvent#isCancelled()}。监听器注册在首次使用时是线程安全的，
 * 分发期间允许并发注册，因此底层使用 {@link CopyOnWriteArrayList}。</p>
 */
public final class WGEventBus {

    private static final List<Registration<?>> REGISTRATIONS = new CopyOnWriteArrayList<>();

    private WGEventBus() {
    }

    /**
     * 注册一个事件监听器。
     *
     * @param type    关注的事件类型
     * @param handler 处理逻辑
     * @param <T>     事件类型
     */
    public static <T extends WGEvent> void register(@Nonnull Class<T> type, @Nonnull Consumer<T> handler) {
        REGISTRATIONS.add(new Registration<>(type, handler));
    }

    /**
     * 分发一个事件。
     *
     * <p>返回同一个事件对象，便于调用方链式读取处理结果。</p>
     *
     * @param event 事件
     * @param <T>   事件类型
     * @return 传入的事件
     */
    public static <T extends WGEvent> T fire(@Nonnull T event) {
        for (Registration<?> registration : REGISTRATIONS) {
            if (registration.type.isInstance(event)) {
                registration.dispatch(event);
            }
        }
        return event;
    }

    /**
     * 一条监听器注册记录。
     *
     * @param type    事件类型
     * @param handler 处理逻辑
     * @param <T>     事件类型
     */
    private record Registration<T extends WGEvent>(Class<T> type, Consumer<T> handler) {

        @SuppressWarnings("unchecked")
        private void dispatch(WGEvent event) {
            handler.accept((T) event);
        }

    }

}
