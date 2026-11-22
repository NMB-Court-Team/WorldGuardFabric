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
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.fabric.FabricPlayer;
import com.sk89q.worldguard.fabric.FabricWorldConfiguration;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import com.sk89q.worldguard.fabric.event.WGEventBus;
import com.sk89q.worldguard.fabric.event.block.UseBlockEvent;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 区域棒（{@code regions.wand} 配置的物品）监听器。
 *
 * <p>玩家手持区域棒右键方块时，输出该位置适用区域的列表与「能否建造」，
 * 并阻止这次右键本身产生交互（与上游 {@code WorldGuardPlayerListener}
 * 的处理一致）。</p>
 *
 * <p>只有具备 {@code worldguard.region.wand} 权限的玩家才会触发；没有该权限时
 * 直接返回，既不输出区域列表，也不取消右键。</p>
 */
public class RegionWandListener {

    /**
     * 注册区域棒监听。必须在区域保护监听器之前注册，否则右键会先被
     * 保护规则拒绝、看不到区域列表。
     */
    public void register() {
        WGEventBus.register(UseBlockEvent.class, this::onUseBlock);
    }

    private void onUseBlock(UseBlockEvent event) {
        ServerPlayer player = event.getCause().getFirstPlayer();
        if (player == null) {
            return;
        }

        ItemStack item = player.getMainHandItem();
        if (item.isEmpty()) {
            return;
        }

        String itemId = BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
        FabricWorldConfiguration config = configOf(event.getWorld());
        if (config == null || !itemId.equals(config.regionWand)) {
            return;
        }

        LocalPlayer localPlayer = FabricPlayer.wrap(player);
        if (!localPlayer.hasPermission("worldguard.region.wand")) {
            return;
        }

        Location location = event.getBlocks().get(0).getLocation();
        RegionQuery query = FabricWorldGuardPlatform.instance().getRegionContainer().createQuery();
        ApplicableRegionSet set = query.getApplicableRegions(location, RegionQuery.QueryOption.SORT);

        if (set.size() > 0) {
            player.sendSystemMessage(Component
                    .literal("Can you build? " + (set.testState(localPlayer, Flags.BUILD) ? "Yes" : "No"))
                    .withStyle(ChatFormatting.YELLOW));

            List<String> ids = new ArrayList<>();
            for (ProtectedRegion region : set) {
                ids.add(region.getId());
            }
            localPlayer.print("Applicable regions: " + String.join(", ", ids));
        } else {
            localPlayer.print("WorldGuard: No defined regions here!");
        }

        event.setCancelled(true);
    }

    private static FabricWorldConfiguration configOf(com.sk89q.worldedit.world.World world) {
        return FabricWorldGuardPlatform.instance().getConfigurationManager().get(world);
    }
}
