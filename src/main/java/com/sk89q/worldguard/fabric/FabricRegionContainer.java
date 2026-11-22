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

import static com.google.common.base.Preconditions.checkNotNull;

import com.sk89q.worldedit.fabric.FabricAdapter;
import com.sk89q.worldedit.math.BlockVector2;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.config.WorldConfiguration;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.ServerLevelData;

import javax.annotation.Nullable;

/**
 * 区域容器的 Fabric 实现，负责把世界与区块的加载事件接到区域管理器上。
 *
 * <p>与上游的差异：Bukkit 版在加载世界时会把"当前已加载区块"批量喂给区域管理器做索引预热，
 * Fabric 侧没有公开的已加载区块枚举接口，因此改为完全依赖后续的区块加载事件。
 * 这只影响首次查询的性能，不影响结果。</p>
 */
public class FabricRegionContainer extends RegionContainer {

    /**
     * 区域查询缓存的失效间隔（单位：刻）。
     */
    private static final int CACHE_INVALIDATION_INTERVAL = 2;

    private int tickCounter;

    @Override
    public void initialize() {
        super.initialize();

        ServerLevelEvents.LOAD.register((server, level) -> load(adapt(level)));
        ServerLevelEvents.UNLOAD.register((server, level) -> unload(adapt(level)));

        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
            RegionManager manager = get(adapt(level));
            if (manager != null) {
                manager.loadChunk(chunkPosition(chunk));
            }
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            RegionManager manager = get(adapt(level));
            if (manager != null) {
                manager.unloadChunk(chunkPosition(chunk));
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            tickCounter++;
            if (tickCounter >= CACHE_INVALIDATION_INTERVAL) {
                tickCounter = 0;
                cache.invalidateAll();
            }
        });
    }

    /**
     * 关闭区域存储（保存所有待写数据并停止后台 I/O 线程）。
     */
    public void shutdown() {
        container.shutdown();
    }

    /**
     * 取得某个世界在存储层使用的名字。
     *
     * <p>FAWE 的 {@code CoreMcWorld#getName()} 返回存档的 level name，主世界、下界、末地三个维度
     * 共用同一个名字，直接拿它当键会让三个维度共用同一份区域数据。这里按原版存档目录的习惯补上
     * 维度后缀（{@code world}、{@code world_nether}、{@code world_the_end}），未加载的世界也可以传空值。</p>
     *
     * @param world 世界，可以为 {@code null}
     * @return 存储名；{@code world} 为 {@code null} 时返回 {@code null}
     */
    @Nullable
    public static String storageName(@Nullable World world) {
        if (world == null) {
            return null;
        }

        ServerLevel level = FabricWorldGuardPlatform.toNativeWorld(world);
        String base = ((ServerLevelData) level.getLevelData()).getLevelName();
        ResourceKey<Level> dimension = level.dimension();

        if (dimension.equals(Level.OVERWORLD)) {
            return base;
        }
        if (dimension.equals(Level.NETHER)) {
            return base + "_nether";
        }
        if (dimension.equals(Level.END)) {
            return base + "_the_end";
        }

        return base + "_" + dimension.identifier().getPath();
    }

    /**
     * 按维度区分世界后取得区域管理器。
     *
     * @param world 世界
     * @return 区域管理器，未加载时返回 {@code null}
     */
    @Override
    @Nullable
    public RegionManager get(World world) {
        return container.get(storageName(world));
    }

    /**
     * 卸载某个维度的区域数据。
     *
     * @param world 世界
     */
    @Override
    public void unload(World world) {
        checkNotNull(world);

        synchronized (lock) {
            container.unload(storageName(world));
        }
    }

    @Override
    @Nullable
    protected RegionManager load(World world) {
        checkNotNull(world);

        WorldConfiguration config = WorldGuard.getInstance().getPlatform().getGlobalStateManager().get(world);
        if (!config.useRegions) {
            return null;
        }

        synchronized (lock) {
            return container.load(storageName(world));
        }
    }

    private static World adapt(ServerLevel level) {
        return FabricAdapter.get().fromNativeWorld(level);
    }

    private static BlockVector2 chunkPosition(LevelChunk chunk) {
        // 26.2 的 ChunkPos 只暴露方块坐标访问器，区块坐标需要右移 4 位。
        return BlockVector2.at(chunk.getPos().getMinBlockX() >> 4, chunk.getPos().getMinBlockZ() >> 4);
    }
}
