package com.sk89q.worldguard.fabric.event;

/**
 * 抽象事件的处理结果。
 *
 * <p>语义与上游 Bukkit 平台的 {@code org.bukkit.event.Event.Result} 一致：
 * {@link #ALLOW} 表示监听器显式允许，{@link #DENY} 表示监听器显式拒绝，
 * {@link #DEFAULT} 表示监听器没有表态、沿用默认规则。</p>
 */
public enum EventResult {

    /** 显式允许。 */
    ALLOW,

    /** 显式拒绝。 */
    DENY,

    /** 未表态，沿用默认规则。 */
    DEFAULT

}
