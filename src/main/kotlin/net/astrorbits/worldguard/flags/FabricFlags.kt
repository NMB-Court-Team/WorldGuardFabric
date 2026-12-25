package net.astrorbits.worldguard.flags

import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.protection.flags.StateFlag
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry

/**
 * 本模组在 core 之外补充的区域标志。
 *
 * 标志注册进 [WorldGuard] 的 flag 注册表后，`/rg flag` 的 flag 名补全、`/rg flags`
 * 的列表输出与客户端标志选择器都会自动列出它，因此新增标志不需要改客户端，
 * 也不需要语言文件里的键。
 */
object FabricFlags {

    /**
     * 告示牌右键的最高优先级开关。染色与上发光属于这次右键。
     *
     * 未设置时不介入，完全沿用原有规则。`allow` 直接放行整次右键，压过 `build`、
     * `interact` 等本次判定会查询的全部区域 flag，点击事件、文本编辑、染色与上发光
     * 都在放行范围内。`deny` 直接取消右键，点击事件、文本编辑、染色与上发光一并挡住。
     */
    @JvmField
    val INTERACT_SIGN: StateFlag = StateFlag("interact-sign", false)

    /**
     * WorldEdit 写入方块的额外开关。默认分组是 `all`，未设置时的默认状态是允许。
     *
     * 只有查询结果为 `deny` 才拒绝玩家的这次写入。`allow` 和未设置都不在这一层拦截，
     * 仍由 `build` 决定，因此 `allow` 不能压过 `build` 的拒绝。非玩家不看这个标志。
     * 拥有区域绕过权限的玩家整次放行，不看这里的 `deny`。
     */
    @JvmField
    val WORLDEDIT: StateFlag = StateFlag("worldedit", true)

    /** 与 entity-item-frame-destroy 一样，deny 额外禁止拆除，allow 仍需建造权限。 */
    @JvmField
    val ENTITY_ARMOR_STAND_DESTROY: StateFlag = StateFlag("entity-armor-stand-destroy", true)

    /** 与 item-frame-rotation 一样，未设置时沿用 build，显式设置只覆盖装备和物品的更换。 */
    @JvmField
    val ARMOR_STAND_EQUIPMENT: StateFlag = StateFlag("armor-stand-equipment", false)

    /**
     * 把本模组补充的标志注册进 flag 注册表。
     *
     * 注册表按名字拒绝重复注册（抛 `FlagConflictException`），这里先判重，使这段
     * 注册逻辑被重复调用时保持幂等。
     */
    @JvmStatic
    fun register() {
        val registry = WorldGuard.getInstance().flagRegistry
        registerIfAbsent(registry, INTERACT_SIGN)
        registerIfAbsent(registry, WORLDEDIT)
        registerIfAbsent(registry, ENTITY_ARMOR_STAND_DESTROY)
        registerIfAbsent(registry, ARMOR_STAND_EQUIPMENT)
    }

    private fun registerIfAbsent(registry: FlagRegistry, flag: StateFlag) {
        if (registry.get(flag.name) == null) {
            registry.register(flag)
        }
    }
}
