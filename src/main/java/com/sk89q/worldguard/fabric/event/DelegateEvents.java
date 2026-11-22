package com.sk89q.worldguard.fabric.event;

/**
 * 抽象事件的便捷操作。
 *
 * <p>这些方法都返回传入的事件对象，方便在监听器里写成一行。</p>
 */
public final class DelegateEvents {

    private DelegateEvents() {
    }

    /**
     * 把事件标记为静默。
     *
     * @param event 事件
     * @param <T>   事件类型
     * @return 传入的事件
     */
    public static <T extends DelegateEvent> T setSilent(T event) {
        event.setSilent(true);
        return event;
    }

    /**
     * 设置事件的静默状态。
     *
     * @param event  事件
     * @param silent 是否静默
     * @param <T>    事件类型
     * @return 传入的事件
     */
    public static <T extends DelegateEvent> T setSilent(T event, boolean silent) {
        event.setSilent(silent);
        return event;
    }

    /**
     * 在允许时把事件标记为 {@link EventResult#ALLOW}。
     *
     * @param event   事件
     * @param allowed 是否允许
     * @param <T>     事件类型
     * @return 传入的事件
     */
    public static <T extends Handleable> T setAllowed(T event, boolean allowed) {
        if (allowed) {
            event.setResult(EventResult.ALLOW);
        }
        return event;
    }

}
