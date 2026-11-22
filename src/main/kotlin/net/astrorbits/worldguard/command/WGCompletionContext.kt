package net.astrorbits.worldguard.command

import com.sk89q.worldedit.WorldEdit
import com.sk89q.worldedit.extension.platform.Actor
import com.sk89q.worldedit.extension.platform.Capability
import com.sk89q.worldguard.LocalPlayer
import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.fabric.FabricRegionContainer
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform
import com.sk89q.worldguard.protection.flags.Flag
import com.sk89q.worldguard.protection.managers.RegionManager
import com.sk89q.worldguard.protection.regions.ProtectedRegion
import com.sk89q.worldguard.protection.regions.RegionContainer
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer

/**
 * 补全所需的运行期上下文：世界、玩家、区域、flag 表。
 *
 * 区域表在同一实例内按世界缓存 1 秒：一次补全请求里可能多次取用区域列表
 * （候选与页码计算），缓存避免重复遍历；实例本身随请求创建，不跨按键复用。
 */
class WGCompletionContext(private val actor: Actor) {

    private var cachedWorld: String? = null
    private var cachedAt: Long = 0
    private var cachedRegions: List<ProtectedRegion> = emptyList()

    /** 在线玩家名。 */
    fun playerNames(): List<String> {
        val server: MinecraftServer = FabricWorldGuardPlatform.currentServer() ?: return emptyList()
        return server.playerList.players.map { it.gameProfile.name }
    }

    /**
     * 已加载世界名。
     *
     * 名字取自存储层（主世界 `world`、下界 `world_nether`、末地 `world_the_end`），
     * 因为 FAWE 的 `CoreMcWorld#getName()` 对三个维度返回同一个存档名，不能直接用于补全或匹配。
     */
    fun worldNames(): List<String> {
        val platform = WorldEdit.getInstance().platformManager.queryCapability(Capability.GAME_HOOKS)
        return platform.worlds.mapNotNull { FabricRegionContainer.storageName(it) }.distinct().sorted()
    }

    /** 当前 Actor 所在世界名；控制台取第一个已加载世界。 */
    fun currentWorldName(): String? {
        if (actor is LocalPlayer) {
            return FabricRegionContainer.storageName(actor.world)
        }
        return worldNames().firstOrNull()
    }

    /** 当前世界的区域列表（缓存 1 秒）。 */
    fun regions(): List<ProtectedRegion> {
        val container: RegionContainer = WorldGuard.getInstance().platform.regionContainer ?: return emptyList()
        val worldName = currentWorldName() ?: return emptyList()
        val now = System.currentTimeMillis()
        if (worldName == cachedWorld && now - cachedAt < CACHE_TTL_MS) {
            return cachedRegions
        }

        val weWorld = WorldEdit.getInstance().platformManager.queryCapability(Capability.GAME_HOOKS)
            .worlds.firstOrNull { FabricRegionContainer.storageName(it) == worldName } ?: return emptyList()
        val manager: RegionManager? = container.get(weWorld)
        val regions = manager?.regions?.values?.sortedBy { it.id.lowercase() } ?: emptyList()

        cachedWorld = worldName
        cachedAt = now
        cachedRegions = regions
        return regions
    }

    /** 全部已注册 flag。 */
    fun flags(): List<Flag<*>> {
        val registry = WorldGuard.getInstance().flagRegistry ?: return emptyList()
        return registry.all.sortedBy { it.name }
    }

    /** 按名字模糊匹配 flag（与 `Flags.fuzzyMatchFlag` 语义一致）。 */
    fun findFlag(name: String): Flag<*>? {
        val registry = WorldGuard.getInstance().flagRegistry ?: return null
        return com.sk89q.worldguard.protection.flags.Flags.fuzzyMatchFlag(registry, name)
    }

    /** 当前玩家的名字（region 归属提示等场景使用）。 */
    fun selfName(): String = actor.name

    companion object {
        private const val CACHE_TTL_MS = 1000L
    }
}
