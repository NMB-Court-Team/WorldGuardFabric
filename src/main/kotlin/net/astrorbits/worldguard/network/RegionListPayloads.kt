package net.astrorbits.worldguard.network

import net.astrorbits.worldguard.WorldGuardFabricMain
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload

/**
 * 客户端请求区域列表的 C2S 包：只带一个世界名，空串表示“玩家当前所在维度”。
 *
 * 请求本身不携带任何写操作，服务端只按玩家权限返回只读快照。
 */
class RegionListRequestC2S private constructor(val worldName: String) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<RegionListRequestC2S> = TYPE

    companion object {
        val ID = WorldGuardFabricMain.id("region_list_request")
        val TYPE = CustomPacketPayload.Type<RegionListRequestC2S>(ID)

        /** 编码：一个 UTF 字符串（世界名，可为空串）。 */
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, RegionListRequestC2S> =
            StreamCodec.of(
                { buf, payload -> buf.writeUtf(payload.worldName) },
                { buf -> RegionListRequestC2S(buf.readUtf()) },
            )

        /** 注册 C2S 包类型，必须在客户端与服务端早期各调用一次。 */
        fun register() {
            PayloadTypeRegistry.serverboundPlay().register(TYPE, CODEC)
        }

        /** 构造一个请求指定世界的包；空串表示当前维度。 */
        fun of(worldName: String = ""): RegionListRequestC2S = RegionListRequestC2S(worldName)
    }
}

/**
 * 单个 flag 的展示信息。
 *
 * @property name flag 名称，来自 `FlagRegistry.getAll()`。
 * @property value 区域上的当前值；没有设置时为空串。
 * @property kind 取值类型（state/boolean/number/group/enum/location/registry/string），客户端据此决定输入框与循环候选。
 * @property suggestions 该类型的候选值，客户端「>」按钮（`worldguard.gui.flag.next`）按它轮换。
 */
data class FlagView(
    val name: String,
    val value: String,
    val kind: String,
    val suggestions: List<String>,
)

/**
 * 单个区域的只读快照，字段全部由服务端计算好后下发。
 *
 * @property id 区域 id。
 * @property type 区域类型（cuboid/polygonal2d/global）。
 * @property priority 优先级。
 * @property parent 父区域 id，没有父区域时为空串。
 * @property minX 包围盒最小 X（含端点）。
 * @property minY 包围盒最小 Y（含端点）。
 * @property minZ 包围盒最小 Z（含端点）。
 * @property maxX 包围盒最大 X（含端点）。
 * @property maxY 包围盒最大 Y（含端点）。
 * @property maxZ 包围盒最大 Z（含端点）。
 * @property owners 所有者数量。
 * @property members 成员数量。
 * @property ownerNames 所有者名字或 UUID 串，按自然顺序截断到 64 个。
 * @property memberNames 成员名字或 UUID 串，按自然顺序截断到 64 个。
 * @property managed 当前玩家是否有权管理该区域（服务端的 `mayRedefine` 结果）。
 * @property flags 该区域已设置的 flag。
 */
data class RegionView(
    val id: String,
    val type: String,
    val priority: Int,
    val parent: String,
    val minX: Int,
    val minY: Int,
    val minZ: Int,
    val maxX: Int,
    val maxY: Int,
    val maxZ: Int,
    val owners: Int,
    val members: Int,
    val managed: Boolean,
    val ownerNames: List<String>,
    val memberNames: List<String>,
    val flags: List<FlagView>,
)

/**
 * 区域列表 S2C 包：世界名、是否就绪、能否新建区域、可见区域与 flag 目录。
 *
 * 服务端只会填入当前玩家有权看到的区域；所有字段都是只读数据，客户端不落盘。
 */
data class RegionListS2C(
    val worldName: String,
    val ready: Boolean,
    val canDefine: Boolean,
    val regions: List<RegionView>,
    val flagCatalog: List<FlagView>,
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<RegionListS2C> = TYPE

    companion object {
        val ID = WorldGuardFabricMain.id("region_list")
        val TYPE = CustomPacketPayload.Type<RegionListS2C>(ID)

        /** 列表与 flag 目录的硬上限，避免一次请求把网络包撑爆。 */
        const val MAX_REGIONS = 512
        const val MAX_FLAGS = 256

        val CODEC: StreamCodec<RegistryFriendlyByteBuf, RegionListS2C> =
            StreamCodec.of(
                { buf, payload -> write(buf, payload) },
                { buf -> read(buf) },
            )

        /** 注册 S2C 包类型，必须在客户端与服务端早期各调用一次。 */
        fun register() {
            PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC)
        }

        private fun write(buf: RegistryFriendlyByteBuf, payload: RegionListS2C) {
            buf.writeUtf(payload.worldName)
            buf.writeBoolean(payload.ready)
            buf.writeBoolean(payload.canDefine)
            buf.writeVarInt(payload.regions.size)
            payload.regions.take(MAX_REGIONS).forEach { region ->
                buf.writeUtf(region.id)
                buf.writeUtf(region.type)
                buf.writeVarInt(region.priority)
                buf.writeUtf(region.parent)
                buf.writeVarInt(region.minX)
                buf.writeVarInt(region.minY)
                buf.writeVarInt(region.minZ)
                buf.writeVarInt(region.maxX)
                buf.writeVarInt(region.maxY)
                buf.writeVarInt(region.maxZ)
                buf.writeVarInt(region.owners)
                buf.writeVarInt(region.members)
                buf.writeBoolean(region.managed)
                writeStrings(buf, region.ownerNames)
                writeStrings(buf, region.memberNames)
                buf.writeVarInt(region.flags.size)
                region.flags.forEach { writeFlag(buf, it) }
            }
            buf.writeVarInt(payload.flagCatalog.size)
            payload.flagCatalog.take(MAX_FLAGS).forEach { writeFlag(buf, it) }
        }

        private fun read(buf: RegistryFriendlyByteBuf): RegionListS2C {
            val worldName = buf.readUtf()
            val ready = buf.readBoolean()
            val canDefine = buf.readBoolean()
            val regions = ArrayList<RegionView>()
            repeat(buf.readVarInt()) {
                regions += RegionView(
                    id = buf.readUtf(),
                    type = buf.readUtf(),
                    priority = buf.readVarInt(),
                    parent = buf.readUtf(),
                    minX = buf.readVarInt(),
                    minY = buf.readVarInt(),
                    minZ = buf.readVarInt(),
                    maxX = buf.readVarInt(),
                    maxY = buf.readVarInt(),
                    maxZ = buf.readVarInt(),
                    owners = buf.readVarInt(),
                    members = buf.readVarInt(),
                    managed = buf.readBoolean(),
                    ownerNames = readStrings(buf),
                    memberNames = readStrings(buf),
                    flags = ArrayList<FlagView>().also { list ->
                        repeat(buf.readVarInt()) { list += readFlag(buf) }
                    },
                )
            }
            val flagCatalog = ArrayList<FlagView>().also { list ->
                repeat(buf.readVarInt()) { list += readFlag(buf) }
            }
            return RegionListS2C(worldName, ready, canDefine, regions, flagCatalog)
        }

        private fun writeFlag(buf: RegistryFriendlyByteBuf, flag: FlagView) {
            buf.writeUtf(flag.name)
            buf.writeUtf(flag.value)
            buf.writeUtf(flag.kind)
            writeStrings(buf, flag.suggestions)
        }

        private fun readFlag(buf: RegistryFriendlyByteBuf): FlagView =
            FlagView(buf.readUtf(), buf.readUtf(), buf.readUtf(), readStrings(buf))

        private fun writeStrings(buf: RegistryFriendlyByteBuf, values: List<String>) {
            buf.writeVarInt(values.size)
            values.forEach(buf::writeUtf)
        }

        private fun readStrings(buf: RegistryFriendlyByteBuf): List<String> =
            ArrayList<String>().also { list -> repeat(buf.readVarInt()) { list += buf.readUtf() } }
    }
}

/** 统一注册 C2S 与 S2C 包类型，服务端与客户端初始化时各调用一次。 */
object RegionListPayloads {
    fun register() {
        RegionListRequestC2S.register()
        RegionListS2C.register()
    }
}