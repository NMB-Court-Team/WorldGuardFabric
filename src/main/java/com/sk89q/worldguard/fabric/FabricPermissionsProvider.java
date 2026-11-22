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

import com.sk89q.worldedit.coremc.CoreMcPermissionsProvider;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 把 WorldEdit/WorldGuard 的字符串权限节点桥接到 Fabric 权限 API。
 *
 * <p>判定顺序：先问 Fabric 权限 API（{@code PermissionContextOwner#checkPermission}），
 * 结果为 {@code DEFAULT} 时回落到原版 OP 等级：OP 等级 ≥ 2（GAMEMASTERS）即视为有权限，
 * 这样在安装了权限模组时可以覆盖，未安装时管理员仍可直接使用。</p>
 */
public class FabricPermissionsProvider implements CoreMcPermissionsProvider {

    private final Set<String> registered = ConcurrentHashMap.newKeySet();

    /**
     * 把 WorldGuard 的权限节点（形如 {@code worldguard.region.define}）转换成 {@link Identifier}。
     *
     * <p>不带命名空间的节点会被解析成 {@code minecraft:<原字符串>}，这仍然是稳定且唯一的键。</p>
     *
     * @param permission 权限节点
     * @return 对应的标识符，非法时返回 {@code null}
     */
    public static Identifier toIdentifier(String permission) {
        return Identifier.tryParse(permission);
    }

    /**
     * 判断玩家是否达到原版 OP 等级 2（GAMEMASTERS）或以上。
     *
     * @param player 玩家
     * @return 是否达到
     */
    public static boolean isOpLevel2(ServerPlayer player) {
        if (player.permissions() instanceof LevelBasedPermissionSet levelSet) {
            return levelSet.level().isEqualOrHigherThan(PermissionLevel.GAMEMASTERS);
        }
        return false;
    }

    @Override
    public boolean hasPermission(ServerPlayer player, String permission) {
        Identifier id = toIdentifier(permission);
        boolean fallback = isOpLevel2(player);

        if (id == null) {
            return fallback;
        }
        if (player instanceof PermissionContextOwner owner) {
            return owner.checkPermission(id, fallback);
        }
        return fallback;
    }

    @Override
    public void registerPermission(String permission) {
        registered.add(permission);
    }

    /**
     * 返回已经登记过的权限节点（供调试与文档核对使用）。
     *
     * @return 权限节点集合
     */
    public Set<String> getRegisteredPermissions() {
        return registered;
    }
}
