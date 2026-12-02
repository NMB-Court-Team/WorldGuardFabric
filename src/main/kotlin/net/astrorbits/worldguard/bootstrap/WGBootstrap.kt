package net.astrorbits.worldguard.bootstrap

import com.sk89q.minecraft.util.commands.SimpleInjector
import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.commands.DebuggingCommands
import com.sk89q.worldguard.commands.GeneralCommands
import com.sk89q.worldguard.commands.ProtectionCommands
import com.sk89q.worldguard.commands.ToggleCommands
import com.sk89q.worldguard.fabric.FabricChatPolicy
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform
import com.sk89q.worldguard.fabric.listener.BlacklistListener
import com.sk89q.worldguard.fabric.listener.BuildPermissionListener
import com.sk89q.worldguard.fabric.listener.ChestProtectionListener
import com.sk89q.worldguard.fabric.listener.RegionProtectionListener
import com.sk89q.worldguard.fabric.listener.RegionWandListener
import net.astrorbits.worldguard.WorldGuardFabricMain
import net.astrorbits.worldguard.dynamics.SectionFreezeSender
import net.astrorbits.worldguard.command.WGCommandRoots
import net.astrorbits.worldguard.command.WGCommandsManager
import net.astrorbits.worldguard.command.WGDebugSuggestCommand
import net.astrorbits.worldguard.event.FabricEventRegistrar
import net.astrorbits.worldguard.flags.FabricFlags
import net.astrorbits.worldguard.guard.RegionEditNotices
import net.astrorbits.worldguard.move.FabricMoveBridge
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files

/**
 * WorldGuard 的启动装配：构造平台、注册命令、接生命周期与 tick。
 *
 * 时序要点：
 * - 模组初始化阶段只做"无副作用"的准备工作（建平台对象、注册命令与事件），
 *   因为此时 WorldEdit 的平台可能还没注册、服务端世界也还没加载。
 * - 服务端进入 `SERVER_STARTED` 后先记录服务端句柄，真正加载配置和区域数据
 *   （`WorldGuard.setup()`）放到下一个 tick，等其它模组把 WorldEdit 注册表填好。
 * - 关闭时先停区域存储（落盘）再停会话，最后断开服务端引用。
 */
object WGBootstrap {

    /** 平台实例；由 `init()` 创建，服务端停止时只关闭其内部组件，引用保留。 */
    private var platform: FabricWorldGuardPlatform? = null

    /** 命令管理器，供补全引擎与调试命令共用。 */
    private var commands: WGCommandsManager? = null

    private var started = false

    /** 是否还需要在下一个服务端 tick 里执行 `WorldGuard.setup()`。 */
    private var pendingSetup = false

    private var tickCounter = 0

    /**
     * 由 `WorldGuardFabricMain.onInitialize` 调用的入口。
     */
    fun init() {
        val configDir = FabricLoader.getInstance().configDir.resolve("worldguard")
        Files.createDirectories(configDir)

        val newPlatform = FabricWorldGuardPlatform()
        platform = newPlatform
        WorldGuard.getInstance().setPlatform(newPlatform)
        // 补充的标志必须在 setup() 加载区域之前注册，否则旧区域里的同名键会被当作未知标志。
        FabricFlags.register()
        RegionEditNotices.register()

        val manager = createCommandsManager()
        commands = manager
        manager.registerPermissions(newPlatform.permissionsProvider)

        FabricEventRegistrar.register()

        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
            WGCommandRoots.register(dispatcher, manager)
            WGDebugSuggestCommand.register(dispatcher)
        }

        ServerLifecycleEvents.SERVER_STARTED.register { server ->
            FabricWorldGuardPlatform.setServer(server)
            newPlatform.configDir = configDir
            // 推迟到下一个 END_SERVER_TICK 装配：WorldEdit 的注册表由其他模组在
            // SERVER_STARTED 里初始化，而同事件的回调顺序不由本模组决定。
            pendingSetup = true
        }

        ServerLifecycleEvents.SERVER_STOPPING.register {
            started = false
            pendingSetup = false
            runCatching {
                if (WorldGuard.getInstance().platform != null) {
                    WorldGuard.getInstance().disable()
                }
            }.onFailure { e ->
                WorldGuardFabricMain.LOGGER.error("Failed to disable WorldGuard cleanly.", e)
            }
            newPlatform.shutdown()
            FabricWorldGuardPlatform.setServer(null)
        }

        ServerTickEvents.END_SERVER_TICK.register {
            if (pendingSetup) {
                pendingSetup = false
                val setupStartedAt = System.nanoTime()
                try {
                    // setup() 内部会通过 platform.load() 完成配置/区域/会话的装配。
                    WorldGuard.getInstance().setup()
                    // 监听器依赖平台已装配完成，因此只能在 setup() 之后注册。
                    BuildPermissionListener().register()
                    // 区域棒必须排在保护监听之前：否则右键会先被规则拒绝，看不到区域列表。
                    RegionWandListener().register()
                    RegionProtectionListener().register()
                    ChestProtectionListener().register()
                    BlacklistListener().register()
                    FabricChatPolicy.register()
                    started = true
                    // 这一拍会挡在玩家进服的路上，耗时打到日志里方便和卡顿峰值对照。
                    WorldGuardFabricMain.LOGGER.info(
                        "WorldGuard setup took {} ms.",
                        (System.nanoTime() - setupStartedAt) / 1_000_000L
                    )
                    WorldGuardFabricMain.LOGGER.info("WorldGuard enabled.")
                } catch (e: Throwable) {
                    started = false
                    WorldGuardFabricMain.LOGGER.error("Failed to initialize WorldGuard; region protection is disabled.", e)
                }
            }
            if (!started) {
                return@register
            }
            tickCounter++
            if (tickCounter >= TICKS_PER_SECOND) {
                tickCounter = 0
                newPlatform.fabricSessionManager?.tick()
            }
            // 移动采样必须每 tick 执行：只有方块坐标变化时才会真正查询区域。
            FabricMoveBridge.tick()
            SectionFreezeSender.tick(it)
        }

        ServerPlayConnectionEvents.JOIN.register { handler, _, _ ->
            if (started) {
                FabricMoveBridge.onJoin(handler.player)
                newPlatform.fabricSessionManager?.onPlayerJoin(handler.player)
            }
        }

        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ ->
            SectionFreezeSender.forget(handler.player)
            if (started) {
                FabricMoveBridge.onDisconnect(handler.player)
            }
        }

        ServerPlayerEvents.AFTER_RESPAWN.register { _, newPlayer, _ ->
            if (started) {
                FabricMoveBridge.onRespawn(newPlayer)
            }
        }

        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register { player, _, _ ->
            if (started) {
                FabricMoveBridge.onLevelChange(player)
            }
        }
    }

    /**
     * 返回当前平台；只有 `init()` 尚未执行时才返回 null（服务端停止不清空该引用）。
     */
    fun platformOrNull(): FabricWorldGuardPlatform? = platform

    /**
     * 返回当前命令管理器，供补全使用。
     */
    fun commandsOrNull(): WGCommandsManager? = commands

    private fun createCommandsManager(): WGCommandsManager {
        val manager = WGCommandsManager()
        manager.injector = SimpleInjector(WorldGuard.getInstance())
        manager.register(ProtectionCommands::class.java)
        manager.register(ToggleCommands::class.java)
        manager.register(GeneralCommands::class.java)
        manager.register(DebuggingCommands::class.java)
        return manager
    }

    private const val TICKS_PER_SECOND = 20
}
