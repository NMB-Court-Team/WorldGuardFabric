package net.astrorbits.worldguard.network

import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.domains.DefaultDomain
import com.sk89q.worldguard.fabric.FabricPlayer
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform
import com.sk89q.worldguard.fabric.util.FabricWorlds
import com.sk89q.worldguard.internal.permission.RegionPermissionModel
import com.sk89q.worldguard.protection.flags.BooleanFlag
import com.sk89q.worldguard.protection.flags.EnumFlag
import com.sk89q.worldguard.protection.flags.Flag
import com.sk89q.worldguard.protection.flags.LocationFlag
import com.sk89q.worldguard.protection.flags.NumberFlag
import com.sk89q.worldguard.protection.flags.RegionGroupFlag
import com.sk89q.worldguard.protection.flags.RegistryFlag
import com.sk89q.worldguard.protection.flags.StateFlag
import com.sk89q.worldguard.protection.regions.ProtectedRegion
import net.astrorbits.worldguard.WorldGuardFabricMain
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.server.level.ServerPlayer

/**
 * 服务端处理器：收到 [RegionListRequestC2S] 后构造只读快照并用 [RegionListS2C] 回包。
 *
 * 这里不修改任何区域数据。是否列出整个世界由 [RegionPermissionModel.mayList] 决定；
 * 没有该权限时按 [isVisible] 逐区域筛选：所有者/成员名单里含该玩家，或玩家的
 * 坐标落在包围盒内。名字集合由 [namesOf] 统一转成字符串并截断到 64 个。
 */
object RegionListServer {
    /** 注册 C2S 接收器；在模组初始化时调用一次。 */
    fun register() {
        ServerPlayNetworking.registerGlobalReceiver(RegionListRequestC2S.TYPE) { payload, context ->
            val player = context.player()
            context.server().execute { handle(player, payload.worldName) }
        }
    }

    private fun handle(player: ServerPlayer, requestedWorld: String) {
        val platform = WorldGuard.getInstance().platform as? FabricWorldGuardPlatform ?: run {
            sendNotReady(player, requestedWorld)
            return
        }

        val localPlayer = try {
            FabricPlayer.wrap(player)
        } catch (e: RuntimeException) {
            WorldGuardFabricMain.LOGGER.warn("Could not wrap player for the region list request.", e)
            sendNotReady(player, requestedWorld)
            return
        }

        val weWorld = FabricWorlds.of(player.level())
        if (weWorld == null) {
            sendNotReady(player, requestedWorld)
            return
        }

        val manager = platform.regionContainer.get(weWorld)
        if (manager == null) {
            sendNotReady(player, requestedWorld)
            return
        }

        val model = RegionPermissionModel(localPlayer)
        val listAll = model.mayList()
        val playerName = player.gameProfile.name
        val playerId = player.uuid
        val blockPos = player.blockPosition()

        val regions = ArrayList<RegionView>()
        for (region in manager.regions.values) {
            if (regions.size >= RegionListS2C.MAX_REGIONS) {
                break
            }
            if (!listAll && !isVisible(region, playerName, playerId, blockPos.x, blockPos.y, blockPos.z)) {
                continue
            }
            regions += toView(region, model)
        }
        regions.sortBy { it.id }

        val catalog = ArrayList<FlagView>()
        for (flag in WorldGuard.getInstance().flagRegistry.getAll()) {
            if (catalog.size >= RegionListS2C.MAX_FLAGS) {
                break
            }
            catalog += FlagView(flag.name, "", kindOf(flag), suggestionsOf(flag))
        }
        catalog.sortBy { it.name }

        ServerPlayNetworking.send(
            player,
            RegionListS2C(
                worldName = requestedWorld.ifBlank { weWorld.id },
                ready = true,
                canDefine = model.mayDefine(),
                regions = regions,
                flagCatalog = catalog,
            ),
        )
    }

    private fun sendNotReady(player: ServerPlayer, requestedWorld: String) {
        ServerPlayNetworking.send(
            player,
            RegionListS2C(
                worldName = requestedWorld,
                ready = false,
                canDefine = false,
                regions = emptyList(),
                flagCatalog = emptyList(),
            ),
        )
    }

    /** 判断区域是否对该玩家可见：所有者、成员，或玩家坐标落在区域的包围盒内。 */
    private fun isVisible(
        region: ProtectedRegion,
        playerName: String,
        playerId: java.util.UUID,
        x: Int,
        y: Int,
        z: Int,
    ): Boolean {
        val owners = region.owners
        val members = region.members
        return owners.contains(playerName) ||
            owners.contains(playerId) ||
            members.contains(playerName) ||
            members.contains(playerId) ||
            (y in region.minimumPoint.y..region.maximumPoint.y &&
                x >= region.minimumPoint.x && x <= region.maximumPoint.x &&
                z >= region.minimumPoint.z && z <= region.maximumPoint.z)
    }

    private fun toView(region: ProtectedRegion, model: RegionPermissionModel): RegionView {
        val owners = region.owners
        val members = region.members
        val flags = region.flags.map { (flag, value) ->
            FlagView(flag.name, displayValue(flag, value), kindOf(flag), emptyList())
        }.sortedBy { it.name }

        return RegionView(
            id = region.id,
            type = region.type.name,
            priority = region.priority,
            parent = region.parent?.id ?: "",
            minX = region.minimumPoint.x,
            minY = region.minimumPoint.y,
            minZ = region.minimumPoint.z,
            maxX = region.maximumPoint.x,
            maxY = region.maximumPoint.y,
            maxZ = region.maximumPoint.z,
            owners = owners.size(),
            members = members.size(),
            managed = runCatching { model.mayRedefine(region) }.getOrDefault(false),
            ownerNames = namesOf(owners),
            memberNames = namesOf(members),
            flags = flags,
        )
    }

    private fun namesOf(domain: DefaultDomain): List<String> =
        domain.players.toList().sorted().take(64)

    private fun displayValue(flag: Flag<*>, value: Any?): String {
        if (value == null) {
            return ""
        }
        return when (flag) {
            is StateFlag, is BooleanFlag, is RegionGroupFlag, is EnumFlag<*> -> value.toString().lowercase()
            is RegistryFlag<*> -> (value as? com.sk89q.worldedit.regions.Region)?.toString() ?: value.toString()
            else -> value.toString()
        }
    }

    /** 把 flag 归类成客户端用来挑候选值与控件的类型。 */
    private fun kindOf(flag: Flag<*>): String = when (flag) {
        is StateFlag -> "state"
        is BooleanFlag -> "boolean"
        is RegionGroupFlag -> "group"
        is EnumFlag<*> -> "enum"
        is NumberFlag<*> -> "number"
        is LocationFlag -> "location"
        is RegistryFlag<*> -> "registry"
        else -> "string"
    }

    @Suppress("UNCHECKED_CAST")
    private fun suggestionsOf(flag: Flag<*>): List<String> = when (flag) {
        is StateFlag -> listOf("allow", "deny", "none")
        is BooleanFlag -> listOf("true", "false")
        is RegionGroupFlag -> listOf("members", "owners", "non_members", "non_owners", "all", "none")
        is EnumFlag<*> -> (flag.enumClass as Class<out Enum<*>>).enumConstants.map { it.name.lowercase() }
        is NumberFlag<*> -> (flag.suggestedValues?.map { it.toString() } ?: emptyList()) + listOf("0", "1", "5", "10")
        is LocationFlag -> listOf("here")
        is RegistryFlag<*> -> flag.registry.keySet().map { it.toString() }.sorted()
        else -> emptyList()
    }
}
