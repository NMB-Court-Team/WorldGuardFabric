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

package com.sk89q.worldguard.fabric.listener;

import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import com.sk89q.worldguard.fabric.FabricWorldConfiguration;
import com.sk89q.worldguard.fabric.FabricPlayer;
import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldguard.fabric.event.DelegateEvent;
import com.sk89q.worldguard.fabric.event.WGEventBus;
import com.sk89q.worldguard.fabric.event.block.BreakBlockEvent;
import com.sk89q.worldguard.fabric.event.block.PlaceBlockEvent;
import com.sk89q.worldguard.fabric.event.block.UseBlockEvent;
import com.sk89q.worldguard.fabric.event.entity.DamageEntityEvent;
import com.sk89q.worldguard.fabric.event.entity.DestroyEntityEvent;
import com.sk89q.worldguard.fabric.event.entity.SpawnEntityEvent;
import com.sk89q.worldguard.fabric.event.entity.UseEntityEvent;
import com.sk89q.worldguard.fabric.util.BlockRef;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldedit.world.entity.EntityType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * 构建权限监听器。
 *
 * <p>本类对应上游的 {@code BuildPermissionListener}，实现的是「管理员级别的
 * 黑白名单」：即使玩家是区域成员，只要缺少对应的 {@code worldguard.build.*}
 * 权限节点，也一样不能放置、破坏或使用方块。它运行在
 * {@link RegionProtectionListener} 之前（注册顺序更早），因为管理员限制优先于
 * 区域规则。</p>
 *
 * <p>权限节点的形状与上游一致，例如方块是
 * {@code worldguard.build.block.stone.place}（新写法）或
 * {@code worldguard.build.block.place.stone}（旧写法），实体是
 * {@code worldguard.build.entity.zombie.damage}。这里用注册表 id 去掉命名空间后的
 * 短名，以保持与上游 {@code Material#name().toLowerCase()} 相同的节点。</p>
 *
 * <p>物品使用（上游的 {@code item.*.use} 节点）尚未接入，因为物品使用事件在本阶段
 * 还没有生产者。</p>
 */
public class BuildPermissionListener {

    /**
     * 把本监听器挂到事件总线上。
     */
    public void register() {
        WGEventBus.register(PlaceBlockEvent.class, this::onPlaceBlock);
        WGEventBus.register(BreakBlockEvent.class, this::onBreakBlock);
        WGEventBus.register(UseBlockEvent.class, this::onUseBlock);
        WGEventBus.register(SpawnEntityEvent.class, this::onSpawnEntity);
        WGEventBus.register(DestroyEntityEvent.class, this::onDestroyEntity);
        WGEventBus.register(UseEntityEvent.class, this::onUseEntity);
        WGEventBus.register(DamageEntityEvent.class, this::onDamageEntity);
    }

    /**
     * 方块被放置时检查 {@code block.<type>.place}。
     *
     * @param event 事件
     */
    public void onPlaceBlock(PlaceBlockEvent event) {
        if (!getWorldConfig(event.getWorld()).buildPermissions) {
            return;
        }
        ServerPlayer player = rootPlayer(event);
        if (player == null) {
            return;
        }

        String type = shortName(event.getEffectiveType().id());
        if (!hasBuildPermission(player, "block." + type + ".place")
                && !hasBuildPermission(player, "block.place." + type)) {
            tellErrorMessage(player, event.getWorld());
            event.setCancelled(true);
        }
    }

    /**
     * 方块被破坏时检查 {@code block.<type>.remove}。
     *
     * @param event 事件
     */
    public void onBreakBlock(BreakBlockEvent event) {
        if (!getWorldConfig(event.getWorld()).buildPermissions) {
            return;
        }
        ServerPlayer player = rootPlayer(event);
        if (player == null) {
            return;
        }

        String type = shortName(event.getEffectiveType().id());
        if (!hasBuildPermission(player, "block." + type + ".remove")
                && !hasBuildPermission(player, "block.remove." + type)) {
            tellErrorMessage(player, event.getWorld());
            event.setCancelled(true);
        }
    }

    /**
     * 方块被使用时按每个方块检查 {@code block.<type>.interact}。
     *
     * @param event 事件
     */
    public void onUseBlock(UseBlockEvent event) {
        if (!getWorldConfig(event.getWorld()).buildPermissions) {
            return;
        }
        ServerPlayer player = rootPlayer(event);
        if (player == null) {
            return;
        }

        boolean blocked = event.filter(location -> {
            BlockType type = blockTypeAt(event, location);
            if (type == null) {
                return true;
            }
            String name = shortName(type.id());
            return hasBuildPermission(player, "block." + name + ".interact")
                    || hasBuildPermission(player, "block.interact." + name);
        }, true);

        if (blocked && !event.isSilent()) {
            tellErrorMessage(player, event.getWorld());
        }
    }

    /**
     * 实体生成时检查 {@code entity.<type>.place}。
     *
     * @param event 事件
     */
    public void onSpawnEntity(SpawnEntityEvent event) {
        if (!getWorldConfig(event.getWorld()).buildPermissions) {
            return;
        }
        ServerPlayer player = rootPlayer(event);
        if (player == null) {
            return;
        }

        String type = shortName(event.getEffectiveType().id());
        if (!hasBuildPermission(player, "entity." + type + ".place")
                && !hasBuildPermission(player, "entity.place." + type)) {
            tellErrorMessage(player, event.getWorld());
            event.setCancelled(true);
        }
    }

    /**
     * 实体被移除时检查 {@code entity.<type>.remove}。
     *
     * @param event 事件
     */
    public void onDestroyEntity(DestroyEntityEvent event) {
        if (!getWorldConfig(event.getWorld()).buildPermissions) {
            return;
        }
        ServerPlayer player = rootPlayer(event);
        if (player == null) {
            return;
        }

        String type = shortName(entityTypeId(event.getEntity()));
        if (!hasBuildPermission(player, "entity." + type + ".remove")
                && !hasBuildPermission(player, "entity.remove." + type)) {
            tellErrorMessage(player, event.getWorld());
            event.setCancelled(true);
        }
    }

    /**
     * 实体被使用时检查 {@code entity.<type>.interact}。
     *
     * @param event 事件
     */
    public void onUseEntity(UseEntityEvent event) {
        if (!getWorldConfig(event.getWorld()).buildPermissions) {
            return;
        }
        ServerPlayer player = rootPlayer(event);
        if (player == null) {
            return;
        }

        String type = shortName(entityTypeId(event.getEntity()));
        if (!hasBuildPermission(player, "entity." + type + ".interact")
                && !hasBuildPermission(player, "entity.interact." + type)) {
            tellErrorMessage(player, event.getWorld());
            event.setCancelled(true);
        }
    }

    /**
     * 实体受伤时检查 {@code entity.<type>.damage}。
     *
     * @param event 事件
     */
    public void onDamageEntity(DamageEntityEvent event) {
        if (!getWorldConfig(event.getWorld()).buildPermissions) {
            return;
        }
        ServerPlayer player = rootPlayer(event);
        if (player == null) {
            return;
        }

        String type = shortName(entityTypeId(event.getEntity()));
        if (!hasBuildPermission(player, "entity." + type + ".damage")
                && !hasBuildPermission(player, "entity.damage." + type)) {
            tellErrorMessage(player, event.getWorld());
            event.setCancelled(true);
        }
    }

    /**
     * 判断玩家是否拥有构建权限。
     *
     * @param player 玩家
     * @param perm   去掉前缀的权限节点
     * @return 是否拥有
     */
    private static boolean hasBuildPermission(ServerPlayer player, String perm) {
        return FabricPlayer.wrap(player).hasPermission("worldguard.build." + perm);
    }

    /**
     * 把拒绝消息发给玩家。
     *
     * @param player 玩家
     * @param world  世界
     */
    private static void tellErrorMessage(ServerPlayer player, World world) {
        String message = getWorldConfig(world).buildPermissionDenyMessage;
        if (!message.isEmpty()) {
            FabricPlayer.wrap(player).printRaw(message);
        }
    }

    /**
     * 取得事件根因玩家。
     *
     * @param event 事件
     * @return 玩家，根因不是玩家时返回 {@code null}
     */
    private static ServerPlayer rootPlayer(DelegateEvent event) {
        return event.getCause().getRootCause() instanceof ServerPlayer player ? player : null;
    }

    /**
     * 去掉命名空间后的注册表短名。
     *
     * @param id 注册表 id
     * @return 短名
     */
    private static String shortName(String id) {
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }

    /**
     * 取得实体类型的注册表 id。
     *
     * @param entity 实体
     * @return 注册表 id
     */
    private static String entityTypeId(Entity entity) {
        EntityType type = EntityType.REGISTRY.get(
                net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
        return type != null ? type.id() : "unknown";
    }

    /**
     * 取得事件目标位置处的方块类型。
     *
     * <p>先按坐标匹配；坐标不在列表里时回退到第一个方块，因为单方块事件的坐标
     * 总是列表里的那一项，回退只用于批量事件。</p>
     *
     * @param event    事件
     * @param location 位置
     * @return 方块类型，方块列表为空时返回 {@code null}
     */
    private static BlockType blockTypeAt(UseBlockEvent event, Location location) {
        for (BlockRef block : event.getBlocks()) {
            if (block.getPosition().x() == location.getBlockX()
                    && block.getPosition().y() == location.getBlockY()
                    && block.getPosition().z() == location.getBlockZ()) {
                return block.getType();
            }
        }
        return event.getBlocks().isEmpty() ? null : event.getBlocks().get(0).getType();
    }

    /**
     * 取得某个世界的配置。
     *
     * @param world 世界
     * @return 世界配置
     */
    private static FabricWorldConfiguration getWorldConfig(World world) {
        return FabricWorldGuardPlatform.instance().getConfigurationManager().get(world);
    }
}
