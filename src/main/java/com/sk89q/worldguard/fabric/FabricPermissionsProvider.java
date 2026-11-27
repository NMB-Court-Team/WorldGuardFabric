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
import com.sk89q.worldedit.fabric.FabricAdapter;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.config.WorldConfiguration;
import com.sk89q.worldguard.internal.platform.WorldGuardPlatform;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.players.ServerOpListEntry;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 把 WorldGuard 的字符串权限接到 Fabric 权限 API。
 *
 * <p>字符串 {@code worldguard.region.define} 对应标识符 {@code worldguard:region.define}：
 * 第一个 {@code .} 之前是命名空间，之后整段保留为路径。权限模组回答 {@code true} 才算拥有该节点。
 * 玩家所在世界的 {@code op-permissions} 为 {@code true}，且原版 OP 等级达到
 * {@link PermissionLevel#GAMEMASTERS} 时，不再询问节点，直接视为拥有全部 WorldGuard 权限。
 * 该键为 {@code false} 时只看节点，OP 等级不授予这些权限。</p>
 *
 * <p>{@link #hasNode(ServerPlayer, String)} 只看节点，不使用 OP 回落。自动无敌和组检查走这条。</p>
 */
public class FabricPermissionsProvider implements CoreMcPermissionsProvider {

    private final Map<String, PermissionNode<Boolean>> nodes = new ConcurrentHashMap<>();

    /**
     * 把 {@code worldguard.region.define} 转成 {@code worldguard:region.define}。
     *
     * <p>第一个 {@code .} 划分命名空间和路径，路径里的 {@code .} 原样保留。
     * 没有分隔符、分隔符在首尾，或命名空间、路径含标识符不允许的字符时返回 {@code null}。</p>
     *
     * @param permission WorldGuard 权限字符串
     * @return 对应标识符；无法映射时返回 {@code null}
     */
    public static Identifier toIdentifier(String permission) {
        if (permission == null) {
            return null;
        }
        int separator = permission.indexOf('.');
        if (separator < 1 || separator >= permission.length() - 1) {
            return null;
        }
        try {
            return Identifier.fromNamespaceAndPath(
                    permission.substring(0, separator),
                    permission.substring(separator + 1));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * 判断玩家的原版 OP 等级是否达到 {@link PermissionLevel#GAMEMASTERS}。
     *
     * <p>当前权限集合是 {@link LevelBasedPermissionSet} 时读该集合的等级。
     * 权限模组换成其它集合时，改读服务器 OP 名单里这份玩家的等级。
     * 名单里没有该玩家，或等级低于 {@code GAMEMASTERS} 时返回 {@code false}。</p>
     *
     * @param player 玩家
     * @return 等级达到 {@code GAMEMASTERS} 时返回 {@code true}
     */
    public static boolean isOpLevel2(ServerPlayer player) {
        if (player.permissions() instanceof LevelBasedPermissionSet levelSet) {
            return levelSet.level().isEqualOrHigherThan(PermissionLevel.GAMEMASTERS);
        }
        ServerOpListEntry entry = player.level().getServer().getPlayerList().getOps().get(player.nameAndId());
        if (entry == null) {
            return false;
        }
        return entry.permissions().level().isEqualOrHigherThan(PermissionLevel.GAMEMASTERS);
    }

    /**
     * 判断玩家是否拥有一条 WorldGuard 权限。
     *
     * <p>所在世界 {@code op-permissions} 为 {@code true} 且 {@link #isOpLevel2(ServerPlayer)}
     * 为 {@code true} 时直接返回 {@code true}。否则只在权限模组对该节点回答 {@code true} 时返回
     * {@code true}。节点无法映射成标识符、权限模组未回答或回答 {@code false} 时返回 {@code false}。
     * 读不到该世界的 {@code op-permissions} 时，按该键的默认值 {@code true} 处理。</p>
     *
     * @param player 玩家
     * @param permission WorldGuard 权限字符串
     * @return 拥有该权限时返回 {@code true}
     */
    @Override
    public boolean hasPermission(ServerPlayer player, String permission) {
        if (opPermissionsEnabled(player) && isOpLevel2(player)) {
            return true;
        }
        return hasNode(player, permission);
    }

    /**
     * 只按权限节点判断，不用 OP 等级代替。
     *
     * <p>权限模组对该节点回答 {@code true} 时返回 {@code true}。未回答、回答 {@code false}、
     * 或字符串无法映射成标识符时返回 {@code false}。</p>
     *
     * @param player 玩家
     * @param permission WorldGuard 权限字符串
     * @return 节点被明确授予时返回 {@code true}
     */
    public boolean hasNode(ServerPlayer player, String permission) {
        PermissionNode<Boolean> node = nodeFor(permission);
        if (node == null || !(player instanceof PermissionContextOwner owner)) {
            return false;
        }
        return Boolean.TRUE.equals(owner.checkPermission(node));
    }

    /**
     * 登记一个权限节点，供 {@link #hasNode(ServerPlayer, String)} 查询。
     *
     * <p>能映射成标识符的字符串会保留对应的 {@link PermissionNode}。
     * 重复登记同一字符串复用已有节点。无法映射的字符串被忽略。
     * 这里不向权限模组发布可枚举清单。</p>
     *
     * @param permission WorldGuard 权限字符串
     */
    @Override
    public void registerPermission(String permission) {
        nodeFor(permission);
    }

    /**
     * 返回已经登记的权限字符串到节点的只读映射。
     *
     * @return 只读映射；键是 {@code worldguard.region.define} 这种字符串，值是对应节点
     */
    public Map<String, PermissionNode<Boolean>> getRegisteredNodes() {
        return Collections.unmodifiableMap(nodes);
    }

    /**
     * 返回已经登记的权限字符串。
     *
     * @return 权限字符串的只读集合
     */
    public Set<String> getRegisteredPermissions() {
        return Collections.unmodifiableSet(nodes.keySet());
    }

    private PermissionNode<Boolean> nodeFor(String permission) {
        if (permission == null || permission.isEmpty()) {
            return null;
        }
        PermissionNode<Boolean> existing = nodes.get(permission);
        if (existing != null) {
            return existing;
        }
        Identifier identifier = toIdentifier(permission);
        if (identifier == null) {
            return null;
        }
        PermissionNode<Boolean> created = PermissionNode.of(identifier);
        PermissionNode<Boolean> raced = nodes.putIfAbsent(permission, created);
        return raced != null ? raced : created;
    }

    /**
     * 玩家所在世界是否让 OP 等级代替全部 WorldGuard 权限。
     *
     * <p>读的是该世界配置的 {@code opPermissions}。平台类型不符、配置管理器或世界转换结果不可用，
     * 或读取过程抛出 {@link RuntimeException} 时返回 {@code true}，与该键的默认值一致。</p>
     */
    private static boolean opPermissionsEnabled(ServerPlayer player) {
        try {
            WorldGuardPlatform platform = WorldGuard.getInstance().getPlatform();
            if (!(platform instanceof FabricWorldGuardPlatform fabric)) {
                return true;
            }
            FabricConfigurationManager manager = fabric.getConfigurationManager();
            if (manager == null) {
                return true;
            }
            World world = FabricAdapter.get().fromNativeWorld(player.level());
            if (world == null) {
                return true;
            }
            WorldConfiguration config = manager.get(world);
            return config.opPermissions;
        } catch (RuntimeException e) {
            return true;
        }
    }
}
