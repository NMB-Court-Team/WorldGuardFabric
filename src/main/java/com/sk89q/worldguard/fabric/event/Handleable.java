package com.sk89q.worldguard.fabric.event;

/**
 * 可携带处理结果的事件。
 *
 * <p>只有监听器可以显式表态的事件才实现本接口；持有结果的监听器需要写回
 * {@link #setResult(EventResult)}，由发起事件的一方读取结果决定后续行为。</p>
 */
public interface Handleable {

    /**
     * 取得当前的处理结果。
     *
     * @return 当前结果，不会是 {@code null}
     */
    EventResult getResult();

    /**
     * 写入处理结果。
     *
     * @param result 新的结果
     */
    void setResult(EventResult result);

}
