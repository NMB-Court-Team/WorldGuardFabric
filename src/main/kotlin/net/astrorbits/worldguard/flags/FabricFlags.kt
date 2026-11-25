package net.astrorbits.worldguard.flags

import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.protection.flags.StateFlag

/**
 * 本模组在 core 之外补充的区域标志。
 *
 * 标志注册进 [WorldGuard] 的 flag 注册表后，`/rg flag` 的 flag 名补全、`/rg flags`
 * 的列表输出与客户端标志选择器都会自动列出它，因此新增标志不需要改客户端，
 * 也不需要语言文件里的键。
 */
object FabricFlags {

    /**
     * 告示牌右键的前置开关。染色与上发光属于这次右键。
     *
     * 未设置时不介入，完全沿用原有规则。`allow` 只在被点的那一面存在服务端点击
     * 事件时放行那一次右键，染色与上发光包含在内，不再看 `interact`。`deny`
     * 直接取消右键，点击事件、文本编辑、染色与上发光一并挡住。
     */
    @JvmField
    val INTERACT_SIGN: StateFlag = StateFlag("interact-sign", false)

    /**
     * 把本模组补充的标志注册进 flag 注册表。
     *
     * 注册表按名字拒绝重复注册（抛 `FlagConflictException`），这里先判重，使这段
     * 注册逻辑被重复调用时保持幂等。
     */
    @JvmStatic
    fun register() {
        val registry = WorldGuard.getInstance().flagRegistry
        if (registry.get(INTERACT_SIGN.name) == null) {
            registry.register(INTERACT_SIGN)
        }
    }
}
