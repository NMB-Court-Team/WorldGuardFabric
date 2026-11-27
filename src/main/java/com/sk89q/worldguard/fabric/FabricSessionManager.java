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
import com.sk89q.worldguard.config.ConfigurationManager;
import com.sk89q.worldguard.session.AbstractSessionManager;
import com.sk89q.worldguard.session.Session;
import com.sk89q.worldguard.session.handler.GodMode;
import com.sk89q.worldguard.session.handler.WaterBreathing;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 会话管理器的 Fabric 实现，负责玩家加入/退出时的会话初始化与每秒一次的 tick。
 *
 * <p>Bukkit 版通过事件监听与调度器驱动，这里由 {@code WGBootstrap} 的 tick 与连接事件驱动。</p>
 */
public class FabricSessionManager extends AbstractSessionManager {

    private static final Logger log = Logger.getLogger(FabricSessionManager.class.getCanonicalName());

    /**
     * 玩家加入时调用：按全局配置降级，然后新建会话或复位已缓存的会话，再套用自动无敌和水下呼吸。
     *
     * <p>{@code security.deop-everyone-on-join} 为 {@code true} 时，先把名单里的该玩家移出 OP 名单。
     * 移出后若不再被当作 OP，有效等级为 0。配置尚未装入时不降级。
     * {@code auto-invincible} 为 {@code true} 时，拥有节点 {@code worldguard.auto-invincible} 的玩家进入无敌。
     * {@code auto-invincible-group} 为 {@code true} 时，属于 {@code wg-invincible} 组的玩家进入无敌。
     * 这两项都不把 OP 等级当成该节点或该组。{@code auto-no-drowning-group} 为 {@code true} 时，
     * 属于 {@code wg-amphibious} 组的玩家在水下呼吸。配置管理器尚未装入，或当前平台不是 Fabric 时，
     * 不降级，也不套用这两种模式；会话仍会新建或复位。</p>
     *
     * @param player 原生玩家
     */
    public void onPlayerJoin(ServerPlayer player) {
        FabricSecurity.deopOnJoin(player);
        LocalPlayer localPlayer = FabricPlayer.wrap(player);
        Session session = getIfPresent(localPlayer);
        if (session == null) {
            session = get(localPlayer);
        } else {
            session.resetState(localPlayer);
        }
        applyConfiguredModes(localPlayer, session);
    }

    /**
     * 按三个全局键给刚进服的玩家打开无敌或水下呼吸。
     *
     * @param player 玩家
     * @param session 该玩家当前会话
     */
    private void applyConfiguredModes(LocalPlayer player, Session session) {
        if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
            return;
        }
        ConfigurationManager config = platform.getGlobalStateManager();
        if (config == null || !(player instanceof FabricPlayer fabricPlayer)) {
            return;
        }
        ServerPlayer nativePlayer = fabricPlayer.getPlayer();
        FabricPermissionsProvider permissions = platform.getPermissionsProvider();
        boolean god = (config.useGodPermission && permissions.hasNode(nativePlayer, "worldguard.auto-invincible"))
                || (config.useGodGroup && fabricPlayer.hasGroup("wg-invincible"));
        if (god && GodMode.set(player, session, true)) {
            log.log(Level.INFO, "Enabled auto-god mode for " + player.getName());
        }
        if (config.useAmphibiousGroup && fabricPlayer.hasGroup("wg-amphibious")
                && WaterBreathing.set(player, session, true)) {
            log.log(Level.INFO, "Enabled water breathing mode for " + player.getName());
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
            // 已断线的玩家没有绕过权限。假人绕过留在区域判定里，不和会话 bypass 混成同一个结果。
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
