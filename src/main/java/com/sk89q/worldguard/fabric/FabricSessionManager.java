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

import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.session.AbstractSessionManager;
import com.sk89q.worldguard.session.Session;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 会话管理器的 Fabric 实现，负责玩家加入/退出时的会话初始化与每秒一次的 tick。
 *
 * <p>Bukkit 版通过事件监听与调度器驱动，这里由 {@code WGBootstrap} 的 tick 与连接事件驱动。</p>
 */
public class FabricSessionManager extends AbstractSessionManager {

    /**
     * 玩家加入时调用：新建会话，或复位已缓存的会话。
     *
     * @param player 原生玩家
     */
    public void onPlayerJoin(ServerPlayer player) {
        LocalPlayer localPlayer = FabricPlayer.wrap(player);
        Session session = getIfPresent(localPlayer);
        if (session == null) {
            get(localPlayer);
        } else {
            session.resetState(localPlayer);
        }
    }

    /**
     * 复位所有在线玩家的会话状态。
     */
    @Override
    public void resetAllStates() {
        MinecraftServer server = FabricWorldGuardPlatform.currentServer();
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            FabricPlayer localPlayer = FabricPlayer.wrap(player);
            Session session = getIfPresent(localPlayer);
            if (session != null) {
                session.resetState(localPlayer);
            }
        }
    }

    /**
     * 每次会话 tick（默认每秒一次），由 {@code WGBootstrap} 调度。
     */
    public void tick() {
        MinecraftServer server = FabricWorldGuardPlatform.currentServer();
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            LocalPlayer localPlayer = FabricPlayer.wrap(player);
            get(localPlayer).tick(localPlayer);
        }
    }

    @Override
    public boolean hasBypass(LocalPlayer player, World world) {
        if (player instanceof FabricPlayer fabricPlayer) {
            // 26.2 的假玩家可能由模组自行实现、并非 ServerPlayer，当前无法识别 NPC；
            // 这里只保留"已断线的玩家不具备绕过权限"的语义，NPC 构建覆盖留待 P4 处理。
            if (fabricPlayer.getPlayer().hasDisconnected()) {
                return false;
            }
        }
        return super.hasBypass(player, world);
    }

    /**
     * 关闭时反初始化所有在线玩家的会话。
     */
    public void shutdown() {
        MinecraftServer server = FabricWorldGuardPlatform.currentServer();
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            LocalPlayer localPlayer = FabricPlayer.wrap(player);
            get(localPlayer).uninitialize(localPlayer);
        }
    }
}
