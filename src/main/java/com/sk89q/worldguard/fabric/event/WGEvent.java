package com.sk89q.worldguard.fabric.event;

/**
 * 本模块内部事件体系的根类型。
 *
 * <p>上游 WorldGuard 直接继承 Bukkit 的 {@code Event}，Fabric 平台没有该体系，
 * 因此这里提供最小的基类：一个取消标记和统一的分发入口
 * {@link WGEventBus#fire(WGEvent)}。事件对象只在本模组内部流转，不对外暴露。</p>
 */
public abstract class WGEvent {

    private boolean cancelled;

    /**
     * 取消事件。
     */
    public final void cancel() {
        setCancelled(true);
    }

    /**
     * 事件是否已被取消。
     *
     * @return 是否取消
     */
    public boolean isCancelled() {
        return cancelled;
    }

    /**
     * 设置取消状态。
     *
     * @param cancelled 是否取消
     */
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

}
