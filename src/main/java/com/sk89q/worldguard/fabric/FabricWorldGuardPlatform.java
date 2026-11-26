/*
 * WorldGuard, a suite of tools for Minecraft
 * Copyright (C) sk89q <http://www.sk89q.com>
 * Copyright (C) WorldGuard team and contributors
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License
 * for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package com.sk89q.worldguard.fabric;

import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.coremc.CoreMcPermissionsProvider;
import com.sk89q.worldedit.coremc.internal.CoreMcPlatform;
import com.sk89q.worldedit.extension.platform.Capability;
import com.sk89q.worldedit.fabric.FabricAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.formatting.text.TextComponent;
import com.sk89q.worldedit.util.report.DataReport;
import com.sk89q.worldedit.util.report.ReportList;
import com.sk89q.worldedit.util.task.Task;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldedit.world.gamemode.GameMode;
import com.sk89q.worldedit.world.gamemode.GameModes;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.config.ConfigurationManager;
import com.sk89q.worldguard.internal.platform.DebugHandler;
import com.sk89q.worldguard.internal.platform.StringMatcher;
import com.sk89q.worldguard.internal.platform.WorldGuardPlatform;
import com.sk89q.worldguard.protection.flags.FlagContext;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import com.sk89q.worldguard.session.SessionManager;
import com.sk89q.worldguard.util.profile.cache.ProfileCache;
import com.sk89q.worldguard.util.profile.resolver.CacheForwardingService;
import com.sk89q.worldguard.util.profile.resolver.CombinedProfileService;
import com.sk89q.worldguard.util.profile.resolver.HttpRepositoryService;
import com.sk89q.worldguard.util.profile.resolver.ProfileService;
import com.sk89q.worldguard.fabric.util.FabricWorlds;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelData;

import java.nio.file.Path;
import java.util.List;
import java.util.logging.Level;

/**
 * {@link WorldGuardPlatform} 的 Fabric 实现。
 *
 * <p>生命周期由 {@code WGBootstrap} 驱动：服务端启动完成后调用 {@link #initialize(Path)}，
 * 关闭时调用 {@link #shutdown()}。加载顺序与上游的 {@code BukkitWorldGuardPlatform} 一致。</p>
 */
public class FabricWorldGuardPlatform implements WorldGuardPlatform {

    private static final String MOD_ID = "worldguardfabric";

    private static volatile MinecraftServer server;

    private Path configDir;
    private FabricConfigurationManager configurationManager;
    private FabricSessionManager sessionManager;
    private FabricRegionContainer regionContainer;
    private FabricStringMatcher stringMatcher;
    private FabricDebugHandler debugHandler;
    private final FabricPermissionsProvider permissionsProvider = new FabricPermissionsProvider();
    private boolean shutdownDone;

    /**
     * 返回当前服务端实例；服务端未启动时返回 {@code null}。
     *
     * @return 当前服务端
     */
    public static MinecraftServer currentServer() {
        return server;
    }

    /**
     * 由引导代码在服务端启动/停止时设置服务端实例。
     *
     * @param server 当前服务端，停止时传 {@code null}
     */
    public static void setServer(MinecraftServer server) {
        FabricWorldGuardPlatform.server = server;
    }

    /**
     * 取得已注册的 WorldEdit 平台实例。
     *
     * @return WorldEdit 的 {@link CoreMcPlatform}
     * @throws IllegalStateException 平台未注册时抛出
     */
    public static CoreMcPlatform requireWePlatform() {
        Object platform = WorldEdit.getInstance().getPlatformManager().queryCapability(Capability.GAME_HOOKS);
        if (platform instanceof CoreMcPlatform coreMcPlatform) {
            return coreMcPlatform;
        }
        throw new IllegalStateException("WorldEdit platform is not a CoreMcPlatform; is FastAsyncWorldEditFabric loading?");
    }

    /**
     * 把 WorldEdit 的世界转换成原生服务端世界。
     *
     * @param world WorldEdit 世界
     * @return 原生世界，无法转换时返回 {@code null}
     */
    public static ServerLevel toNativeWorld(World world) {
        if (world == null) {
            return null;
        }
        try {
            return FabricAdapter.get().toNativeWorld(world);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 设置配置目录。必须在调用 {@link WorldGuard#setup()} 前设置，
     * 因为 {@code setup()} 会先用 {@link #getConfigDir()} 创建 profile 缓存目录。
     *
     * @param configDir 配置目录
     */
    public void setConfigDir(Path configDir) {
        this.configDir = configDir;
    }

    /**
     * 初始化平台（在 {@link WorldGuard#setup()} 内部通过 {@link #load()} 调用）。
     *
     * @param configDir 配置目录
     */
    public void initialize(Path configDir) {
        this.configDir = configDir;
        shutdownDone = false;

        stringMatcher = new FabricStringMatcher();
        sessionManager = new FabricSessionManager();
        configurationManager = new FabricConfigurationManager(configDir);
        configurationManager.load();
        regionContainer = new FabricRegionContainer();
        regionContainer.initialize();
        debugHandler = new FabricDebugHandler();

        requireWePlatform().setPermissionsProvider(permissionsProvider);
        CoreMcPermissionsProvider.setCurrent(permissionsProvider);

        WorldGuard.logger.log(Level.INFO, "WorldGuard platform initialized (config: " + configDir + ").");
    }

    /**
     * 关闭平台：先停区域存储（保存数据并停掉后台计时器与线程池），再停会话与世界配置。
     *
     * <p>同一次运行里重复调用不会再次保存。下次 {@link #initialize(Path)} 会重新允许关闭，
     * 否则同一个 JVM 里第二次开服后，新的区域 I/O 计时器不会在停服时被取消。</p>
     */
    public void shutdown() {
        if (shutdownDone) {
            return;
        }
        shutdownDone = true;
        if (regionContainer != null) {
            regionContainer.shutdown();
        }
        if (sessionManager != null) {
            sessionManager.shutdown();
        }
        if (configurationManager != null) {
            configurationManager.unload();
        }
    }

    /**
     * 返回权限桥实现，供命令补全等模块复用。
     *
     * @return 权限桥
     */
    public FabricPermissionsProvider getPermissionsProvider() {
        return permissionsProvider;
    }

    /**
     * 返回会话管理器的具体类型，供 tick 桥调用。
     *
     * @return 会话管理器
     */
    public FabricSessionManager getFabricSessionManager() {
        return sessionManager;
    }

    @Override
    public String getPlatformName() {
        return "WorldGuard on Fabric";
    }

    @Override
    public String getPlatformVersion() {
        return FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("unknown");
    }

    @Override
    public void notifyFlagContextCreate(FlagContext.FlagContextBuilder flagContextBuilder) {
        // Fabric 侧没有需要补充的 flag context 信息。
    }

    @Override
    public ConfigurationManager getGlobalStateManager() {
        return configurationManager;
    }

    @Override
    public StringMatcher getMatcher() {
        return stringMatcher;
    }

    @Override
    public SessionManager getSessionManager() {
        return sessionManager;
    }

    @Override
    public void broadcastNotification(String message) {
        MinecraftServer current = currentServer();
        if (current == null) {
            return;
        }
        for (ServerPlayer player : current.getPlayerList().getPlayers()) {
            if (permissionsProvider.hasPermission(player, "worldguard.notify")) {
                FabricPlayer.wrap(player).printRaw(message);
            }
        }
    }

    @Override
    public void broadcastNotification(TextComponent component) {
        MinecraftServer current = currentServer();
        if (current == null) {
            return;
        }
        for (ServerPlayer player : current.getPlayerList().getPlayers()) {
            if (permissionsProvider.hasPermission(player, "worldguard.notify")) {
                FabricPlayer.wrap(player).print(component);
            }
        }
    }

    @Override
    public void load() {
        if (configDir == null) {
            throw new IllegalStateException("WorldGuard config dir has not been set; call setConfigDir() before setup().");
        }
        initialize(configDir);
    }

    @Override
    public void unload() {
        shutdown();
    }

    @Override
    public FabricRegionContainer getRegionContainer() {
        return regionContainer;
    }

    /**
     * 取得当前的 Fabric 平台实例。
     *
     * <p>只在 {@code WorldGuard.setup()} 成功之后调用，否则会得到别的平台实现
     * 或抛出类型转换异常。</p>
     *
     * @return 平台实例
     */
    public static FabricWorldGuardPlatform instance() {
        return (FabricWorldGuardPlatform) WorldGuard.getInstance().getPlatform();
    }

    /**
     * 取得配置管理器。
     *
     * @return 配置管理器
     */
    public FabricConfigurationManager getConfigurationManager() {
        return configurationManager;
    }

    @Override
    public DebugHandler getDebugHandler() {
        return debugHandler;
    }

    @Override
    public GameMode getDefaultGameMode() {
        MinecraftServer current = currentServer();
        if (current == null) {
            return GameModes.SURVIVAL;
        }
        return GameModes.get(current.getWorldData().getGameType().getName());
    }

    @Override
    public Path getConfigDir() {
        return configDir;
    }

    @Override
    @Deprecated(forRemoval = true)
    public int stackPlayerInventory(LocalPlayer localPlayer) {
        if (localPlayer instanceof FabricPlayer fabricPlayer) {
            return fabricPlayer.compactInventory();
        }
        return 0;
    }

    @Override
    public ProtectedRegion getSpawnProtection(World world) {
        MinecraftServer current = currentServer();
        if (current == null) {
            return null;
        }

        ServerLevel level = toNativeWorld(world);
        if (level == null) {
            return null;
        }

        // 与原版一致：只有出生点所在维度受保护，其它维度（下界、末地）没有出生点保护。
        LevelData.RespawnData respawnData = current.getRespawnData();
        if (!level.dimension().equals(respawnData.dimension())) {
            return null;
        }

        int radius = getSpawnProtectionRadius(current);
        if (radius <= 0) {
            return null;
        }

        // 原版按水平切比雪夫距离判定，因此几何上用"整根世界高度 + 水平方形"表示。
        BlockPos spawnPos = respawnData.pos();
        int minY = world.getMinY();
        int maxY = world.getMaxY();
        BlockVector3 min = BlockVector3.at(spawnPos.getX() - radius, minY, spawnPos.getZ() - radius);
        BlockVector3 max = BlockVector3.at(spawnPos.getX() + radius, maxY, spawnPos.getZ() + radius);

        // 这个区域只用于 /rg define 时的重叠提示，不注册进 RegionManager。
        return new ProtectedCuboidRegion("__spawn_protection__", min, max);
    }

    /**
     * 读取原版出生点保护半径。
     *
     * <p>与原版 {@code DedicatedServer#isUnderSpawnProtection} 一致，半径来自
     * {@code server.properties} 的 {@code spawn-protection}（默认 16）；集成的本地服务端
     * 没有该配置项，因此按 0 处理（等同于无保护）。</p>
     *
     * @param current 当前服务端
     * @return 保护半径，没有保护时为 0
     */
    private static int getSpawnProtectionRadius(MinecraftServer current) {
        if (current instanceof DedicatedServer dedicatedServer) {
            return dedicatedServer.spawnProtectionRadius();
        }
        return 0;
    }

    @Override
    public void addPlatformReports(ReportList report) {
        ReportList platform = new ReportList("Platform");
        DataReport minecraft = new DataReport("Minecraft");
        minecraft.append("Version", SharedConstants.getCurrentVersion().name());
        minecraft.append("Protocol", SharedConstants.getCurrentVersion().protocolVersion());
        platform.add(minecraft);

        DataReport mods = new DataReport("Mods");
        for (ModContainer container : FabricLoader.getInstance().getAllMods()) {
            ModMetadata metadata = container.getMetadata();
            mods.append(metadata.getId(), metadata.getName() + " " + metadata.getVersion().getFriendlyString());
        }
        platform.add(mods);

        DataReport worlds = new DataReport("Worlds");
        MinecraftServer current = currentServer();
        if (current == null) {
            worlds.append("Status", "无数据来源");
        } else {
            for (ServerLevel level : current.getAllLevels()) {
                com.sk89q.worldedit.world.World world = FabricWorlds.of(level);
                String name = world != null ? world.getName() : level.dimension().identifier().toString();
                worlds.append(name, "loaded");
            }
        }
        platform.add(worlds);
        report.add(platform);

        DataReport scheduler = new DataReport("Scheduler");
        List<Task<?>> tasks = WorldGuard.getInstance().getSupervisor().getTasks();
        if (tasks.isEmpty()) {
            scheduler.append("Status", "无数据来源");
        } else {
            for (Task<?> task : tasks) {
                scheduler.append(task.getName(), task.getState().name());
            }
        }
        report.add(scheduler);

        DataReport performance = new DataReport("Performance");
        performance.append("Status", "无数据来源");
        report.add(performance);
    }

    @Override
    public ProfileService createProfileService(ProfileCache profileCache) {
        return new CacheForwardingService(
                new CombinedProfileService(new FabricOnlineProfileService(), HttpRepositoryService.forMinecraft()),
                profileCache);
    }
}
