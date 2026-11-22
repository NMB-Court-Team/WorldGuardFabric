package com.sk89q.worldguard.fabric.event;

/**
 * 一次可以影响多个方块或实体的事件。
 *
 * <p>批量事件在被过滤到没有任何目标时，{@link #getResult()} 会返回
 * {@link EventResult#DENY}，但监听器本身可能并没有显式拒绝。需要区分这两种
 * 情况时读取 {@link #getExplicitResult()}。</p>
 */
public interface BulkEvent {

    /**
     * 取得监听器显式写入的结果，而不考虑目标列表是否为空。
     *
     * @return 显式结果
     */
    EventResult getExplicitResult();

}
