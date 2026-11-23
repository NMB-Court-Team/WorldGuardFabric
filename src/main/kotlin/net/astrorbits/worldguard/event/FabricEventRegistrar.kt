package net.astrorbits.worldguard.event

import com.sk89q.worldedit.fabric.FabricAdapter
import com.sk89q.worldedit.math.BlockVector3
import com.sk89q.worldedit.world.block.BlockType
import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.fabric.FabricPlayer
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform
import com.sk89q.worldguard.fabric.cause.Cause
import com.sk89q.worldguard.fabric.event.WGEventBus
import com.sk89q.worldguard.fabric.event.block.BreakBlockEvent
import com.sk89q.worldguard.fabric.event.block.UseBlockEvent
import com.sk89q.worldguard.fabric.event.entity.DamageEntityEvent
import com.sk89q.worldguard.fabric.event.entity.UseEntityEvent
import com.sk89q.worldguard.fabric.util.BlockRef
import com.sk89q.worldguard.fabric.util.FabricWorlds
import net.astrorbits.worldguard.WorldGuardFabricMain
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.level.block.state.BlockState

/**
 * 把 Fabric API 的原生回调翻译成模块内的抽象事件。
 *
 * 这一层只做「取参数 → 构造事件 → 交给 [WGEventBus]」，判定逻辑全部在监听器里，
 * 因此事件层可以脱离 Fabric 单独测试。目前接了四个回调：破坏方块、右键方块、
 * 右键实体与生物受伤。
 *
 * 注册时机：在模组初始化时就挂到 Fabric 的回调上，但事件只有在区域功能装配完成后
 * 才会真正被监听器处理；装配前触发的写入由 FAWE 闸门与平台空值检查放行。
 */
object FabricEventRegistrar {

    /**
     * 注册本层负责的四个回调：破坏方块、右键方块、右键实体与生物受伤。
     */
    fun register() {
        registerBlockBreak()
        registerUseBlock()
        registerUseEntity()
        registerEntityDamage()
    }

    /**
     * 玩家破坏方块（在方块被真正移除之前触发，返回 `false` 取消）。
     */
    private fun registerBlockBreak() {
        PlayerBlockBreakEvents.BEFORE.register { world, player, pos, state, _ ->
            // 同一批回调在客户端也会触发（客户端要预测破坏结果），这里只处理服务端世界。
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
        UseBlockCallback.EVENT.register { player, world, _, hit ->
            if (world.isClientSide) {
                return@register InteractionResult.PASS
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
     * 玩家右键实体（用于 `interact` 与装饰物相关 flag）。
     */
    private fun registerUseEntity() {
        UseEntityCallback.EVENT.register { player, _, _, entity, _ ->
            if (player.level().isClientSide) {
                return@register InteractionResult.PASS
            }
            try {
                val event = UseEntityEvent(Cause.create(player), entity)
                if (WGEventBus.fire(event).isCancelled) InteractionResult.FAIL else InteractionResult.PASS
            } catch (e: RuntimeException) {
                WorldGuardFabricMain.LOGGER.warn("Failed to process an entity use event; allowing it.", e)
                InteractionResult.PASS
            }
        }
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
                // 区域 flag `invincible` 与 /god 都通过会话状态表达，先按会话判定。
                if (entity is ServerPlayer) {
                    val platform = WorldGuard.getInstance().getPlatform() as? FabricWorldGuardPlatform
                    val manager = platform?.fabricSessionManager
                    if (manager != null) {
                        val localPlayer = FabricPlayer.wrap(entity)
                        if (manager.get(localPlayer).isInvincible(localPlayer)) {
                            return@register false
                        }
                    }
                }
                val causeEntity = source.entity ?: source.directEntity
                val cause = causeEntity?.let { Cause.create(it) } ?: Cause.unknown()
                val event = DamageEntityEvent(cause, entity)
                !WGEventBus.fire(event).isCancelled
            } catch (e: RuntimeException) {
                WorldGuardFabricMain.LOGGER.warn("Failed to process an entity damage event; allowing it.", e)
                true
            }
        }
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
