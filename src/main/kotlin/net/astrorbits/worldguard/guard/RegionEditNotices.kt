package net.astrorbits.worldguard.guard

import com.sk89q.worldedit.entity.Player
import com.sk89q.worldedit.extension.platform.Actor
import com.sk89q.worldedit.util.formatting.text.TextComponent
import net.astrorbits.fawe.guard.CommandEditScope
import net.astrorbits.worldguard.i18n.LocaleTranslator

/**
 * WorldEdit 命令期间，区域闸门拒绝写入的次数。
 *
 * 计数只在 [CommandEditScope] 处于活动状态时增加。命令结束、编辑会话已经关闭后，
 * 按原因各发一条红色错误：先 WorldEdit，后建造。执行者不是玩家时不发。
 * 计数在发送前清零，同一次命令不会把次数留到下一条命令。
 */
object RegionEditNotices {
    private const val WORLDEDIT_KEY: String = "worldguard.message.worldedit.denied"
    private const val BUILD_KEY: String = "worldguard.message.worldedit.build_denied"

    private val worldEditDenials = ThreadLocal.withInitial { 0 }
    private val buildDenials = ThreadLocal.withInitial { 0 }

    @Volatile
    private var registered = false

    /**
     * 向命令作用域登记结束回调。
     *
     * 重复调用不会登记第二次。须在玩家能够执行 WorldEdit 命令之前调用。
     */
    fun register() {
        if (registered) {
            return
        }
        registered = true
        CommandEditScope.register { actor -> deliver(actor) }
    }

    /**
     * 记一次 `worldedit` 为 deny 的拒绝。命令作用域之外不计数。
     */
    fun recordWorldEditDenial() {
        if (CommandEditScope.isActive()) {
            worldEditDenials.set(worldEditDenials.get() + 1)
        }
    }

    /**
     * 记一次建造规则拒绝，包括非成员默认不能建造。命令作用域之外不计数。
     */
    fun recordBuildDenial() {
        if (CommandEditScope.isActive()) {
            buildDenials.set(buildDenials.get() + 1)
        }
    }

    private fun deliver(actor: Actor) {
        val worldEditCount = worldEditDenials.get()
        val buildCount = buildDenials.get()
        worldEditDenials.set(0)
        buildDenials.set(0)
        if (actor !is Player) {
            return
        }
        val locale = actor.locale.toString()
        if (worldEditCount > 0) {
            actor.printError(TextComponent.of(LocaleTranslator.translate(locale, WORLDEDIT_KEY)))
        }
        if (buildCount > 0) {
            actor.printError(TextComponent.of(LocaleTranslator.translate(locale, BUILD_KEY)))
        }
    }
}
