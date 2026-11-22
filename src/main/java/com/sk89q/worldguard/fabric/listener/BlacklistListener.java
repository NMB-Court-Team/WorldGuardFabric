/*
 * WorldGuard, a suite of tools for Minecraft
 * Copyright (C) sk89q <http://www.sk89q.com>
 * Copyright (C) WorldGuard team and contributors
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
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

import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.blacklist.Blacklist;
import com.sk89q.worldguard.blacklist.event.BlockBreakBlacklistEvent;
import com.sk89q.worldguard.blacklist.event.BlockInteractBlacklistEvent;
import com.sk89q.worldguard.blacklist.event.BlockPlaceBlacklistEvent;
import com.sk89q.worldguard.blacklist.event.ItemAcquireBlacklistEvent;
import com.sk89q.worldguard.blacklist.event.ItemDestroyWithBlacklistEvent;
import com.sk89q.worldguard.blacklist.event.ItemEquipBlacklistEvent;
import com.sk89q.worldguard.blacklist.event.ItemUseBlacklistEvent;
import com.sk89q.worldguard.blacklist.target.Target;
import com.sk89q.worldguard.fabric.FabricPlayer;
import com.sk89q.worldguard.fabric.FabricWorldConfiguration;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import com.sk89q.worldguard.fabric.event.WGEventBus;
import com.sk89q.worldguard.fabric.event.block.BreakBlockEvent;
import com.sk89q.worldguard.fabric.event.block.PlaceBlockEvent;
import com.sk89q.worldguard.fabric.event.block.UseBlockEvent;
import com.sk89q.worldguard.fabric.event.entity.DestroyEntityEvent;
import com.sk89q.worldguard.fabric.event.entity.SpawnEntityEvent;
import com.sk89q.worldguard.fabric.event.inventory.UseItemEvent;
import com.sk89q.worldguard.fabric.util.BlockRef;
import com.sk89q.worldguard.fabric.util.FabricTargets;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * 黑名单监听器（Fabric 版）。
 *
 * <p>对应上游 {@code BlacklistListener}：把破坏、放置、交互、使用物品、
 * 生成与销毁实体这些事件转换成黑名单事件，交给该世界的 {@link Blacklist}
 * 判定。命中规则时由 {@code DenyAction} 等动作写日志并拒绝事件。</p>
 *
 * <p>上游还会拦截背包点击、拖拽、创造模式物品与手持切换，本移植版目前没有
 * 对应的事件来源，这些入口暂时不覆盖。</p>
 */
public class BlacklistListener {

    /**
     * 注册所有黑名单监听。
     */
    public void register() {
        WGEventBus.register(BreakBlockEvent.class, this::onBreakBlock);
        WGEventBus.register(PlaceBlockEvent.class, this::onPlaceBlock);
        WGEventBus.register(UseBlockEvent.class, this::onUseBlock);
        WGEventBus.register(SpawnEntityEvent.class, this::onSpawnEntity);
        WGEventBus.register(DestroyEntityEvent.class, this::onDestroyEntity);
        WGEventBus.register(UseItemEvent.class, this::onUseItem);
    }

    private void onBreakBlock(BreakBlockEvent event) {
        Blacklist blacklist = getBlacklist(event.getWorld());
        if (blacklist == null) {
            return;
        }

        LocalPlayer player = playerOf(event);
        boolean allowed = true;

        for (BlockRef block : event.getBlocks()) {
            Target target = FabricTargets.of(block.getType());
            if (target == null) {
                continue;
            }

            BlockBreakBlacklistEvent blacklistEvent =
                    new BlockBreakBlacklistEvent(player, block.getPosition(), target);
            if (!blacklist.check(blacklistEvent, false, false)) {
                allowed = false;
            }
        }

        // 主手工具也可能被 blacklist 禁止（例如禁止用打火石破坏某物）。
        ServerPlayer nativePlayer = nativePlayerOf(event);
        if (nativePlayer != null && !event.getBlocks().isEmpty()) {
            ItemStack item = nativePlayer.getMainHandItem();
            Target itemTarget = FabricTargets.of(item);
            if (itemTarget != null) {
                ItemDestroyWithBlacklistEvent blacklistEvent = new ItemDestroyWithBlacklistEvent(
                        player, event.getBlocks().get(0).getPosition(), itemTarget);
                if (!blacklist.check(blacklistEvent, false, false)) {
                    allowed = false;
                }
            }
        }

        if (!allowed) {
            event.setCancelled(true);
        }
    }

    private void onPlaceBlock(PlaceBlockEvent event) {
        Blacklist blacklist = getBlacklist(event.getWorld());
        if (blacklist == null) {
            return;
        }

        LocalPlayer player = playerOf(event);
        for (BlockRef block : event.getBlocks()) {
            Target target = FabricTargets.of(block.getType());
            if (target == null) {
                continue;
            }

            BlockPlaceBlacklistEvent blacklistEvent =
                    new BlockPlaceBlacklistEvent(player, block.getPosition(), target);
            if (!blacklist.check(blacklistEvent, false, false)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private void onUseBlock(UseBlockEvent event) {
        Blacklist blacklist = getBlacklist(event.getWorld());
        if (blacklist == null) {
            return;
        }

        LocalPlayer player = playerOf(event);
        for (BlockRef block : event.getBlocks()) {
            Target target = FabricTargets.of(block.getType());
            if (target == null) {
                continue;
            }

            BlockInteractBlacklistEvent blacklistEvent =
                    new BlockInteractBlacklistEvent(player, block.getPosition(), target);
            if (!blacklist.check(blacklistEvent, false, false)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private void onSpawnEntity(SpawnEntityEvent event) {
        Blacklist blacklist = getBlacklist(event.getWorld());
        if (blacklist == null) {
            return;
        }

        // 生成实体的规则按「使用对应物品」处理（上游用的是材料到物品的映射）。
        Target target = FabricTargets.relatedItem(event.getEffectiveType().id());
        if (target == null) {
            return;
        }

        LocalPlayer player = playerOf(event);
        ItemUseBlacklistEvent blacklistEvent =
                new ItemUseBlacklistEvent(player, event.getTarget().toVector().toBlockPoint(), target);
        if (!blacklist.check(blacklistEvent, false, false)) {
            event.setCancelled(true);
        }
    }

    private void onDestroyEntity(DestroyEntityEvent event) {
        Blacklist blacklist = getBlacklist(event.getWorld());
        if (blacklist == null) {
            return;
        }

        LocalPlayer player = playerOf(event);
        String entityId = event.getEntity() == null
                ? null
                : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(event.getEntity().getType()).toString();
        if (entityId == null) {
            return;
        }

        // 掉落的物品被拾取时按「获得物品」判定，其余实体按「破坏方块」判定。
        Target target = FabricTargets.relatedItem(entityId);
        if (target == null) {
            return;
        }

        if ("minecraft:item".equals(entityId)) {
            ItemAcquireBlacklistEvent blacklistEvent = new ItemAcquireBlacklistEvent(
                    player, event.getTarget().toVector().toBlockPoint(), target);
            if (!blacklist.check(blacklistEvent, false, true)) {
                event.setCancelled(true);
            }
        } else {
            BlockBreakBlacklistEvent blacklistEvent = new BlockBreakBlacklistEvent(
                    player, event.getTarget().toVector().toBlockPoint(), target);
            if (!blacklist.check(blacklistEvent, false, false)) {
                event.setCancelled(true);
            }
        }
    }

    private void onUseItem(UseItemEvent event) {
        Blacklist blacklist = getBlacklist(event.getWorld());
        if (blacklist == null) {
            return;
        }

        Target target = FabricTargets.of(event.getItemStack());
        if (target == null) {
            return;
        }

        ServerPlayer nativePlayer = nativePlayerOf(event);
        LocalPlayer player = nativePlayer == null ? null : FabricPlayer.wrap(nativePlayer);
        com.sk89q.worldedit.math.BlockVector3 position = nativePlayer == null
                ? com.sk89q.worldedit.math.BlockVector3.ZERO
                : com.sk89q.worldedit.math.BlockVector3.at(
                nativePlayer.getBlockX(), nativePlayer.getBlockY(), nativePlayer.getBlockZ());

        ItemUseBlacklistEvent blacklistEvent = new ItemUseBlacklistEvent(player, position, target);
        if (!blacklist.check(blacklistEvent, false, false)) {
            event.setCancelled(true);
            return;
        }

        // 盔甲穿上时额外按「装备物品」判定。
        if (isArmor(event.getItemStack())) {
            ItemEquipBlacklistEvent equipEvent = new ItemEquipBlacklistEvent(player, position, target);
            if (!blacklist.check(equipEvent, false, true)) {
                event.setCancelled(true);
            }
        }
    }

    /**
     * 判断物品是否是盔甲（26.2 里盔甲不再有独立的 {@code ArmorItem} 类，
     * 而是通过 {@code EQUIPPABLE} 组件声明可穿戴槽位）。
     *
     * @param stack 物品栈
     * @return 是否是可穿在头、胸、腿、脚上的物品
     */
    private static boolean isArmor(ItemStack stack) {
        net.minecraft.world.item.equipment.Equippable equippable =
                stack.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
        if (equippable == null) {
            return false;
        }

        net.minecraft.world.entity.EquipmentSlot slot = equippable.slot();
        return slot == net.minecraft.world.entity.EquipmentSlot.HEAD
                || slot == net.minecraft.world.entity.EquipmentSlot.CHEST
                || slot == net.minecraft.world.entity.EquipmentSlot.LEGS
                || slot == net.minecraft.world.entity.EquipmentSlot.FEET;
    }

    @Nullable
    private static Blacklist getBlacklist(World world) {
        FabricWorldConfiguration config = configOf(world);
        return config == null ? null : config.getBlacklist();
    }

    @Nullable
    private static FabricWorldConfiguration configOf(World world) {
        try {
            return FabricWorldGuardPlatform.instance().getConfigurationManager().get(world);
        } catch (RuntimeException e) {
            // 平台尚未装配（例如服务器还在启动）时静默跳过，下次事件再试。
            return null;
        }
    }

    @Nullable
    private static LocalPlayer playerOf(com.sk89q.worldguard.fabric.event.DelegateEvent event) {
        ServerPlayer player = nativePlayerOf(event);
        return player == null ? null : FabricPlayer.wrap(player);
    }

    @Nullable
    private static ServerPlayer nativePlayerOf(com.sk89q.worldguard.fabric.event.DelegateEvent event) {
        return event.getCause().getFirstPlayer();
    }
}
