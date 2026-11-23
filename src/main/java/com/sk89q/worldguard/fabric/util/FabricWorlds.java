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

package com.sk89q.worldguard.fabric.util;

import com.sk89q.worldedit.fabric.FabricAdapter;
import com.sk89q.worldedit.world.World;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * 原版世界与 WorldEdit 世界之间的转换工具。
 *
 * <p>转换本身交给 {@link FabricAdapter#fromNativeWorld(Level)}；这里额外过滤两种
 * 拿不到服务端世界的情况：参数为 {@code null}，以及客户端世界
 * （{@code ClientLevel} 不是 {@code ServerLevel}，直接转换会抛
 * {@code ClassCastException}）。事件层在客户端也会收到同一批回调，过滤后
 * 客户端侧会当作"没有世界"直接放行。</p>
 */
public final class FabricWorlds {

    private FabricWorlds() {
    }

    /**
     * 取得实体所在的世界。
     *
     * @param entity 实体
     * @return WorldEdit 世界，实体或其世界为空时返回 {@code null}
     */
    @Nullable
    public static World of(@Nullable Entity entity) {
        return entity == null ? null : of(entity.level());
    }

    /**
     * 把原版世界转换成 WorldEdit 世界。
     *
     * @param level 原版世界
     * @return WorldEdit 世界，参数为 {@code null} 或客户端世界时返回 {@code null}
     */
    @Nullable
    public static World of(@Nullable Level level) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return null;
        }
        return FabricAdapter.get().fromNativeWorld(serverLevel);
    }
}
