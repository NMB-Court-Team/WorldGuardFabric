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

import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.fabric.FabricPlayer;
import com.sk89q.worldguard.fabric.FabricWorldConfiguration;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import com.sk89q.worldguard.fabric.event.WGEventBus;
import com.sk89q.worldguard.fabric.event.block.BreakBlockEvent;
import com.sk89q.worldguard.fabric.event.block.PlaceBlockEvent;
import com.sk89q.worldguard.fabric.event.block.UseBlockEvent;
import com.sk89q.worldguard.fabric.util.BlockRef;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

/**
 * 告示牌箱子保护监听器。
 *
 * <p>对应上游 {@code ChestProtectionListener} 的前三个处理器：放置箱子、
 * 破坏箱子/告示牌、打开箱子/告示牌。上游还有 {@code SignChangeEvent}（写入
 * {@code [Lock]} 时的校验），本移植版还没有告示牌编辑事件，留待后续阶段。</p>
 */
public class ChestProtectionListener {

    /**
     * 注册所有箱子保护监听。
     */
    public void register() {
        WGEventBus.register(PlaceBlockEvent.class, this::onPlaceBlock);
        WGEventBus.register(BreakBlockEvent.class, this::onBreakBlock);
        WGEventBus.register(UseBlockEvent.class, this::onUseBlock);
    }

    private void onPlaceBlock(PlaceBlockEvent event) {
        FabricWorldConfiguration config = configOf(event.getWorld());
        if (config == null || !config.signChestProtection) {
            return;
        }

        ServerPlayer player = event.getCause().getFirstPlayer();
        if (player == null || event.isSilent()) {
            return;
        }

        if (!config.getChestProtection().isChest(event.getEffectiveType())) {
            return;
        }

        LocalPlayer localPlayer = FabricPlayer.wrap(player);
        for (BlockRef block : event.getBlocks()) {
            if (config.isChestProtectedPlacement(block.getLocation(), localPlayer)) {
                event.setCancelled(true);
                player.sendSystemMessage(net.minecraft.network.chat.Component
                        .literal("This spot is for a chest that you don't have permission for.")
                        .withStyle(ChatFormatting.DARK_RED));
                return;
            }
        }
    }

    private void onBreakBlock(BreakBlockEvent event) {
        FabricWorldConfiguration config = configOf(event.getWorld());
        if (config == null || !config.signChestProtection) {
            return;
        }

        ServerPlayer player = event.getCause().getFirstPlayer();
        if (player == null) {
            // 没有玩家时只拦「受保护」的方块，不发送消息。
            for (BlockRef block : event.getBlocks()) {
                if (config.isChestProtected(block.getLocation())) {
                    event.setCancelled(true);
                    return;
                }
            }
            return;
        }

        LocalPlayer localPlayer = FabricPlayer.wrap(player);
        for (BlockRef block : event.getBlocks()) {
            if (config.isChestProtected(block.getLocation(), localPlayer)) {
                event.setCancelled(true);
                if (!event.isSilent()) {
                    player.sendSystemMessage(net.minecraft.network.chat.Component
                            .literal("This chest is protected.")
                            .withStyle(ChatFormatting.DARK_RED));
                }
                return;
            }
        }
    }

    private void onUseBlock(UseBlockEvent event) {
        FabricWorldConfiguration config = configOf(event.getWorld());
        if (config == null || !config.signChestProtection) {
            return;
        }

        ServerPlayer player = event.getCause().getFirstPlayer();
        if (player == null) {
            return;
        }

        LocalPlayer localPlayer = FabricPlayer.wrap(player);
        for (BlockRef block : event.getBlocks()) {
            Location location = block.getLocation();
            if (config.isChestProtected(location, localPlayer)) {
                event.setCancelled(true);
                if (!event.isSilent()) {
                    player.sendSystemMessage(net.minecraft.network.chat.Component
                            .literal("This chest is protected.")
                            .withStyle(ChatFormatting.DARK_RED));
                }
                return;
            }
        }
    }

    private static FabricWorldConfiguration configOf(World world) {
        FabricWorldGuardPlatform platform = FabricWorldGuardPlatform.instance();
        return platform.getConfigurationManager().get(world);
    }
}
