package net.astrorbits.worldguard.event

import com.sk89q.worldedit.fabric.FabricAdapter
import com.sk89q.worldedit.math.BlockVector3
import com.sk89q.worldedit.world.block.BlockType
import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.fabric.FabricDamagePolicy
import com.sk89q.worldguard.fabric.FabricPlayer
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform
import com.sk89q.worldguard.fabric.cause.Cause
import com.sk89q.worldguard.fabric.event.WGEventBus
import com.sk89q.worldguard.fabric.FabricSpawnReasons
import com.sk89q.worldguard.fabric.event.block.BreakBlockEvent
import com.sk89q.worldguard.fabric.event.block.PlaceBlockEvent
import com.sk89q.worldguard.fabric.event.block.UseBlockEvent
import com.sk89q.worldguard.fabric.event.entity.DamageEntityEvent
import com.sk89q.worldguard.fabric.event.entity.DestroyEntityEvent
import com.sk89q.worldguard.fabric.event.entity.SpawnEntityEvent
import com.sk89q.worldguard.fabric.event.entity.UseEntityEvent
import com.sk89q.worldguard.fabric.util.BlockRef
import com.sk89q.worldguard.fabric.util.FabricWorlds
import net.astrorbits.worldguard.WorldGuardFabricMain
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents
import com.sk89q.worldguard.fabric.util.FabricWorldRules
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.core.BlockPos
import net.minecraft.core.dispenser.BlockSource
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.block.state.BlockState

/**
 * 把 Fabric API 的原生回调翻译成模块内的抽象事件。
 *
 * 这一层把 Fabric 回调和 Mixin 调用转成模块内事件，再交给 [WGEventBus]。
 * Fabric 回调接了破坏方块、右键方块、右键物品、右键实体与生物受伤。生物生成、生成前检查、
 * 手持刷怪蛋、实体移除和方块放置没有对应的 Fabric 回调，由 Mixin 调用本对象的方法来派发。
 * 生物加入世界时，区块加载、维度传送，以及不是受检生物的实体，在派发监听器之前放行。
 * 其余是否取消由监听器决定。
 *
 * 注册时机：在模组初始化时就挂到 Fabric 的回调上，但事件只有在区域功能装配完成后
 * 才会真正被监听器处理；装配前触发的写入由 FAWE 闸门与平台空值检查放行。
 */
object FabricEventRegistrar {

    /**
     * 注册本层负责的回调：破坏方块、右键方块、右键物品、右键实体与生物受伤。
     */
    fun register() {
        registerBlockBreak()
        registerUseBlock()
        registerUseItem()
        registerUseEntity()
        registerEntityDamage()
    }

    /**
     * 玩家破坏方块（在方块被真正移除之前触发，返回 `false` 取消）。
     */
    private fun registerBlockBreak() {
        PlayerBlockBreakEvents.BEFORE.register { world, player, pos, state, _ ->
            // 客户端世界没有服务端区域数据，直接允许破坏。
            if (world.isClientSide) {
                return@register true
            }
            try {
                val weWorld = FabricWorlds.of(world) ?: return@register true
                val block = BlockRef(weWorld, BlockVector3.at(pos.x, pos.y, pos.z), blockTypeOf(state))
                val event = BreakBlockEvent(Cause.create(player), block)
                !WGEventBus.fire(event).isCancelled
            } catch (e: RuntimeException) {
                WorldGuardFabricMain.LOGGER.warn("Failed to process a block break event; allowing it.", e)
                true
            }
        }
    }

    /**
     * 玩家右键方块（用于交互类 flag，例如箱子、按钮、床）。
     *
     * 方块放置走单独的 Mixin，因此这里不处理放置判定，避免一次右键被判定两次。
     */
    private fun registerUseBlock() {
        UseBlockCallback.EVENT.register { player, world, hand, hit ->
            if (world.isClientSide) {
                return@register InteractionResult.PASS
            }
            if (feetUseDenied(player, world, hand)) {
                return@register InteractionResult.FAIL
            }
            try {
                val weWorld = FabricWorlds.of(world) ?: return@register InteractionResult.PASS
                val block = BlockRef(
                    weWorld,
                    BlockVector3.at(hit.blockPos.x, hit.blockPos.y, hit.blockPos.z),
                    blockTypeOf(world.getBlockState(hit.blockPos))
                )
                val event = UseBlockEvent(Cause.create(player), block)
                if (WGEventBus.fire(event).isCancelled) InteractionResult.FAIL else InteractionResult.PASS
            } catch (e: RuntimeException) {
                WorldGuardFabricMain.LOGGER.warn("Failed to process a block use event; allowing it.", e)
                InteractionResult.PASS
            }
        }
    }

    /**
     * 手持 `event-handling.emit-block-use-at-feet` 中的物品右键时，先在脚下方块发一次方块使用。
     *
     * 点到方块时，右键方块回调已经先做过同一次检查。这里覆盖点空气后仍会使用物品的情况。
     */
    private fun registerUseItem() {
        UseItemCallback.EVENT.register { player, world, hand ->
            if (world.isClientSide) {
                return@register InteractionResult.PASS
            }
            if (feetUseDenied(player, world, hand)) InteractionResult.FAIL else InteractionResult.PASS
        }
    }

    /**
     * 脚下方块的使用被拒绝时返回 true。物品不在补发名单里时返回 false。
     */
    private fun feetUseDenied(player: Player, world: Level, hand: InteractionHand): Boolean {
        if (!FabricWorldRules.emitsBlockUseAtFeet(world, player.getItemInHand(hand))) {
            return false
        }
        val below = player.blockPosition().below()
        val weWorld = FabricWorlds.of(world) ?: return false
        return try {
            val block = BlockRef(
                weWorld,
                BlockVector3.at(below.x, below.y, below.z),
                blockTypeOf(world.getBlockState(below))
            )
            WGEventBus.fire(UseBlockEvent(Cause.create(player), block)).isCancelled
        } catch (e: RuntimeException) {
            WorldGuardFabricMain.LOGGER.warn("Failed to process a block use at the player's feet; allowing it.", e)
            false
        }
    }

    /**
     * 玩家右键实体（用于 `interact` 与装饰物相关 flag）。
     */
    private fun registerUseEntity() {
        UseEntityCallback.EVENT.register { player, _, hand, entity, _ ->
            if (player.level().isClientSide) {
                return@register InteractionResult.PASS
            }
            try {
                val event = UseEntityEvent(Cause.create(player), entity, hand)
                if (WGEventBus.fire(event).isCancelled) InteractionResult.FAIL else InteractionResult.PASS
            } catch (e: RuntimeException) {
                WorldGuardFabricMain.LOGGER.warn("Failed to process an entity use event; allowing it.", e)
                InteractionResult.PASS
            }
        }
    }

    /** 发射器直接穿戴装备，不经过玩家右键。区域归属取发射器位置，判定位置取盔甲架。 */
    @JvmStatic
    fun denyArmorStandDispense(source: BlockSource, stand: ArmorStand): Boolean {
        val world = FabricWorlds.of(source.level()) ?: return false
        val pos = source.pos()
        val block = BlockRef(world, BlockVector3.at(pos.x, pos.y, pos.z), blockTypeOf(source.state()))
        return WGEventBus.fire(UseEntityEvent(Cause.create(block), stand)).isCancelled
    }

    /**
     * 生物受伤（用于 PvP、伤害动物与伤害类 flag）。
     *
     * 原因链优先取伤害的「真正来源」（例如射箭的人），没有时退回直接来源（箭、
     * 火球本身），再由 [Cause] 继续沿控制链向上展开，因此 PvP 判定能追到弓手。
     */
    private fun registerEntityDamage() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register { entity, source, _ ->
            try {
                // 区域 flag `invincible` 与 /god 都通过会话状态表达，先按会话拒绝伤害。
                // regions.invincibility-removes-mobs 为 true 时，同时移除攻击的生物；弹射物改为移除射手。玩家和已驯服生物不移除。
                if (entity is ServerPlayer) {
                    val platform = WorldGuard.getInstance().getPlatform() as? FabricWorldGuardPlatform
                    val manager = platform?.fabricSessionManager
                    if (manager != null) {
                        val localPlayer = FabricPlayer.wrap(entity)
                        if (manager.get(localPlayer).isInvincible(localPlayer)) {
                            FabricDamagePolicy.discardAttacker(entity, source)
                            return@register false
                        }
                    }
                }
                !denyDamage(entity, source)
            } catch (e: RuntimeException) {
                WorldGuardFabricMain.LOGGER.warn("Failed to process an entity damage event; allowing it.", e)
                true
            }
        }
    }

    /** 末地水晶等非生物不会触发 ALLOW_DAMAGE，由各自的 Mixin 调用。 */
    @JvmStatic
    fun denyDamage(entity: Entity, source: DamageSource): Boolean {
        val event = DamageEntityEvent(Cause.fromDamageSource(source), entity, source)
        return WGEventBus.fire(event).isCancelled
    }

    /**
     * 生物加入世界前派发生成事件。
     *
     * 区块加载和维度传送不是新的生成，直接放行。非生物实体也放行，避免把
     * 掉落物、经验球和载具送进生物生成判定。
     *
     * @param entity 即将加入世界的实体
     * @return 监听器取消了这次生成时返回 true
     */
    @JvmStatic
    fun denyFreshEntity(entity: Entity): Boolean {
        if (entity.level().isClientSide) {
            return false
        }
        val reason = FabricSpawnReasons.take(entity)
        if (reason == EntitySpawnReason.LOAD || reason == EntitySpawnReason.DIMENSION_TRAVEL) {
            return false
        }
        val event = SpawnEntityEvent(Cause.unknown(), entity)
        event.setSpawnContext(reason, false)
        if (!com.sk89q.worldguard.fabric.FabricSpawnPolicy.isCheckedMob(event)) {
            return false
        }
        return WGEventBus.fire(event).isCancelled
    }

    /**
     * 自然刷怪在创建实体之前派发生成事件。
     *
     * @param level 服务端世界
     * @param type 即将生成的原版实体类型
     * @param pos 生成位置
     * @return 监听器取消了这次生成时返回 true
     */
    @JvmStatic
    fun denyPreNaturalSpawn(level: ServerLevel, type: net.minecraft.world.entity.EntityType<*>, pos: BlockPos): Boolean {
        val world = FabricWorlds.of(level) ?: return false
        val id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString()
        val weType = com.sk89q.worldedit.world.entity.EntityType.REGISTRY.get(id) ?: return false
        val location = com.sk89q.worldedit.util.Location(world, pos.x + 0.5, pos.y.toDouble(), pos.z + 0.5)
        val event = SpawnEntityEvent(Cause.unknown(), location, weType)
        event.setSpawnContext(EntitySpawnReason.NATURAL, true)
        return WGEventBus.fire(event).isCancelled
    }

    /**
     * 手持刷怪蛋生成生物之前派发生成事件。
     *
     * 事件带使用者，位置取生物实际出现的方块，因此区域 `build`、`entity.<type>.place`
     * 权限节点和黑名单都按这名玩家判定。使用者不是服务端玩家时按未知来源处理。
     *
     * @param user 使用者，可能为 null
     * @param level 服务端世界
     * @param type 即将生成的原版实体类型
     * @param spawnPos 生物实际出现的方块
     * @return 监听器取消了这次使用时返回 true
     */
    @JvmStatic
    fun denySpawnEggUse(user: LivingEntity?, level: ServerLevel, type: net.minecraft.world.entity.EntityType<*>, spawnPos: BlockPos): Boolean {
        if (level.isClientSide) {
            return false
        }
        val world = FabricWorlds.of(level) ?: return false
        val id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString()
        val weType = com.sk89q.worldedit.world.entity.EntityType.REGISTRY.get(id) ?: return false
        val location = com.sk89q.worldedit.util.Location(world, spawnPos.x + 0.5, spawnPos.y.toDouble(), spawnPos.z + 0.5)
        val cause = if (user is ServerPlayer) Cause.create(user) else Cause.unknown()
        val event = SpawnEntityEvent(cause, location, weType)
        event.setSpawnContext(EntitySpawnReason.SPAWN_ITEM_USE, false)
        return WGEventBus.fire(event).isCancelled
    }

    /**
     * 实体即将被破坏时派发移除事件。
     *
     * @param entity 将被移除的实体
     * @param cause 破坏原因
     * @return 监听器取消了这次移除时返回 true
     */
    @JvmStatic
    fun denyRemoval(entity: Entity, cause: Cause): Boolean {
        if (entity.level().isClientSide) {
            return false
        }
        return WGEventBus.fire(DestroyEntityEvent(cause, entity)).isCancelled
    }

    /**
     * 方块放置前先看藤蔓式梯子，再派发放置事件。
     *
     * <p>{@code physics.vine-like-rope-ladders} 为 true 时，不能把梯子放在另一架梯子上方。
     * 区域允许或拒绝只由已注册的放置监听器决定。</p>
     *
     * @param item 正在放置的方块物品
     * @param context 放置上下文，[BlockPlaceContext.getClickedPos] 是方块将要占据的位置
     * @return 梯子被这条规则拦住，或监听器取消了这次放置时返回 true
     */
    @JvmStatic
    fun denyBlockPlacement(item: BlockItem, context: BlockPlaceContext): Boolean {
        val level = context.level
        if (level.isClientSide) {
            return false
        }
        val pos = context.clickedPos
        if (FabricWorldRules.denyRopeLadder(level, pos, item.block)) {
            return true
        }
        val world = FabricWorlds.of(level) ?: return false
        val blockType = FabricAdapter.get().fromNativeBlockState(item.block.defaultBlockState()).blockType
        val block = BlockRef(world, BlockVector3.at(pos.x, pos.y, pos.z), blockType)
        val player = context.player
        val cause = if (player is ServerPlayer) Cause.create(player) else Cause.unknown()
        return WGEventBus.fire(PlaceBlockEvent(cause, block)).isCancelled
    }

    /**
     * 把原版方块状态转成 WorldEdit 方块类型。
     *
     * @param state 原版方块状态
     * @return WorldEdit 方块类型
     */
    private fun blockTypeOf(state: BlockState): BlockType =
        FabricAdapter.get().fromNativeBlockState(state).blockType
}
