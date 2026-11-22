package net.astrorbits.worldguard.guard

import com.sk89q.worldedit.extension.platform.Actor
import com.sk89q.worldedit.world.World
import net.astrorbits.fawe.guard.RegionEditGuard
import net.astrorbits.worldguard.WorldGuardFabricMain

/**
 * FastAsyncWorldEdit 的区域写入闸门。
 *
 * P0 阶段只做占位：`allows` 恒为 `true`，首次被调用时打一条日志，用来确认 FAWE 确实加载了本模组的入口点。
 * 真正的区域判定在 P2 接入（同时会带 [com.sk89q.worldedit.extension.platform.Actor] 的权限上下文）。
 */
class RegionEditGuardImpl : RegionEditGuard {
    private var announced = false

    override fun allows(world: World, x: Int, y: Int, z: Int, actor: Actor?): Boolean {
        if (!announced) {
            announced = true
            WorldGuardFabricMain.LOGGER.info(
                "FAWE region edit guard reached (world={}, actor={}); region checks are not wired yet.",
                world.name,
                actor?.name ?: "none"
            )
        }
        return true
    }
}
