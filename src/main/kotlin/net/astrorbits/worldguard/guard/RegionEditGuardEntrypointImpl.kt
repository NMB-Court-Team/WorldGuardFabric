package net.astrorbits.worldguard.guard

import net.astrorbits.fawe.guard.RegionEditGuard
import net.astrorbits.fawe.guard.RegionEditGuardEntrypoint

/**
 * FAWE 约定的 `fastasyncworldedit:region_guard` 入口点实现。
 *
 * FAWE 会在启动时枚举该入口点并调用 [create]；返回值参与"所有闸门都允许才允许写入"的判定。
 */
object RegionEditGuardEntrypointImpl : RegionEditGuardEntrypoint {
    override fun create(): RegionEditGuard = RegionEditGuardImpl()
}
