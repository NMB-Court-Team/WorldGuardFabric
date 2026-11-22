package com.sk89q.worldguard.fabric.event;

import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldguard.protection.flags.StateFlag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 带原因链与相关 flag 列表的抽象事件基类。
 *
 * <p>对应上游 {@code com.sk89q.worldguard.bukkit.event.DelegateEvent}，区别是
 * 不再包装 Bukkit 事件，也不再有 Bukkit 的 {@code HandlerList}；取消状态直接
 * 映射为 {@link EventResult#DENY}，因此监听器写入 {@link EventResult#ALLOW}
 * 后 {@link #isCancelled()} 仍为 {@code false}。</p>
 */
public abstract class DelegateEvent extends WGEvent implements Handleable {

    private final Cause cause;
    private final List<StateFlag> relevantFlags = new ArrayList<>();
    private EventResult result = EventResult.DEFAULT;
    private boolean silent;

    /**
     * 创建事件。
     *
     * @param cause 原因链，{@code null} 视为未知原因
     */
    protected DelegateEvent(@Nullable Cause cause) {
        this.cause = cause == null ? Cause.unknown() : cause;
    }

    /**
     * 取得原因链。
     *
     * @return 原因链，不会是 {@code null}
     */
    public Cause getCause() {
        return cause;
    }

    /**
     * 取得与该事件相关的 flag 列表。
     *
     * <p>本类只提供容器，目前没有代码往里写入；监听器的 flag 组合由
     * {@code RegionProtectionListener#combine} 在判定时按需拼装。保留该列表是
     * 为了与上游的调试与静默处理路径对齐。</p>
     *
     * @return 可变的 flag 列表
     */
    public List<StateFlag> getRelevantFlags() {
        return relevantFlags;
    }

    @Override
    public EventResult getResult() {
        return result;
    }

    @Override
    public void setResult(EventResult result) {
        this.result = result;
    }

    @Override
    public boolean isCancelled() {
        return getResult() == EventResult.DENY;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        setResult(cancelled ? EventResult.DENY : EventResult.DEFAULT);
    }

    /**
     * 事件是否处于静默模式。
     *
     * <p>静默事件不向玩家发送拒绝提示，用于区域查询内部触发的二次判定。</p>
     *
     * @return 是否静默
     */
    public boolean isSilent() {
        return silent;
    }

    /**
     * 设置静默模式。
     *
     * @param silent 是否静默
     * @return 本事件，便于链式调用
     */
    public DelegateEvent setSilent(boolean silent) {
        this.silent = silent;
        return this;
    }

    /**
     * 在允许时把结果设为 {@link EventResult#ALLOW}，拒绝时不做任何事。
     *
     * @param allowed 是否允许
     */
    public void setAllowed(boolean allowed) {
        if (allowed) {
            setResult(EventResult.ALLOW);
        }
    }

}
