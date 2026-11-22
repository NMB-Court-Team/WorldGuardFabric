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
import com.sk89q.worldedit.extension.platform.Capability;
import com.sk89q.worldedit.util.report.Unreported;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.config.YamlConfigurationManager;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.logging.Level;

/**
 * 全局配置与世界配置的管理器，对应上游的 {@code BukkitConfigurationManager}。
 */
public class FabricConfigurationManager extends YamlConfigurationManager {

    @Unreported
    private final Path dataFolder;

    @Unreported
    private final ConcurrentMap<String, FabricWorldConfiguration> worlds = new ConcurrentHashMap<>();

    /**
     * 创建配置管理器。
     *
     * @param dataFolder 配置根目录（{@code <config>/worldguard}）
     */
    public FabricConfigurationManager(Path dataFolder) {
        super();
        this.dataFolder = dataFolder;
    }

    /**
     * 返回已加载的世界配置集合。
     *
     * @return 世界配置集合
     */
    public Collection<FabricWorldConfiguration> getWorldConfigs() {
        return worlds.values();
    }

    @Override
    public File getDataFolder() {
        return dataFolder.toFile();
    }

    @Override
    public void copyDefaults() {
        try {
            FabricResources.copyIfMissing(dataFolder.resolve("config.yml"), "/defaults/config.yml");
        } catch (IOException e) {
            log.log(Level.SEVERE, "Failed to unpack default configuration: " + e.getMessage(), e);
        }
    }

    @Override
    public void unload() {
        worlds.clear();
    }

    @Override
    public void postLoad() {
        for (World world : WorldEdit.getInstance().getPlatformManager()
                .queryCapability(Capability.GAME_HOOKS).getWorlds()) {
            get(world);
        }
        getConfig().save();
    }

    @Override
    public FabricWorldConfiguration get(World world) {
        return get(FabricRegionContainer.storageName(world));
    }

    /**
     * 取得某个世界的配置，不存在时按默认模板创建。
     *
     * <p>键是存储名而不是原版世界名：主世界为存档名，其它维度带维度后缀
     * （见 {@link FabricRegionContainer#storageName}），它同时决定 {@code worlds/<name>} 目录。</p>
     *
     * @param worldName 存储名（维度限定的世界名）
     * @return 该世界的配置
     */
    public FabricWorldConfiguration get(String worldName) {
        FabricWorldConfiguration config = worlds.get(worldName);
        FabricWorldConfiguration newConfig = null;

        while (config == null) {
            if (newConfig == null) {
                Path worldFolder = getWorldsFolder().resolve(worldName);
                try {
                    Files.createDirectories(worldFolder);
                } catch (IOException e) {
                    log.log(Level.SEVERE, "Failed to create world configuration folder for '" + worldName + "': " + e.getMessage(), e);
                }
                newConfig = new FabricWorldConfiguration(worldFolder, worldName, getConfig());
            }
            worlds.putIfAbsent(worldName, newConfig);
            config = worlds.get(worldName);
        }

        return config;
    }

    /**
     * 返回存放各世界配置的目录。
     *
     * @return 世界配置目录
     */
    public Path getWorldsFolder() {
        return dataFolder.resolve("worlds");
    }
}
