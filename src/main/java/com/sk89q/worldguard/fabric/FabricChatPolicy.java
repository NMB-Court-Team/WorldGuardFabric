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

package com.sk89q.worldguard.fabric;

import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.commands.CommandUtils;
import com.sk89q.worldguard.fabric.util.FabricWorlds;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import com.sk89q.worldguard.util.command.CommandFilter;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Set;

/**
 * 聊天与玩家命令的区域过滤。
 *
 * <p>发言看发送者脚下的 {@code send-chat}。收件人各自看脚下的 {@code receive-chat}。
 * 两条都是默认允许，只有显式拒绝才拦截。玩家所在世界没有启用区域，或该玩家正在绕过区域时，
 * 不拦截他的发言、收信和命令。</p>
 *
 * <p>命令比较的是玩家输入的文本：补上前导 {@code /}、忽略大小写，并去掉 {@code minecraft:}
 * 这样的命名空间。{@code allowed-cmds} 为空时不启用白名单。白名单非空时，没有以前缀命中的命令不能执行。
 * {@code blocked-cmds} 非空时，以前缀命中的命令不能执行。两份名单都非空时要同时满足：
 * 先被白名单排除的不能执行，白名单放过但命中黑名单的也不能执行。
 * 控制台，以及来源不是玩家的命令，不在这里检查。</p>
 */
public final class FabricChatPolicy {

    private FabricChatPolicy() {
    }

    /**
     * 在区域装配完成之后注册聊天发送回调。
     */
    public static void register() {
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register(FabricChatPolicy::allowOutgoingChat);
    }

    /**
     * 这条玩家聊天能否广播。
     *
     * <p>不看消息正文。玩家自己打出的字，以及由该玩家执行后要广播的 {@code /say}、{@code /me}，
     * 都走这个回调。死亡和进服消息不走这里。</p>
     *
     * <p>发送者的 {@code send-chat} 为拒绝时返回 {@code false}，并给发送者发 {@code deny-message}，
     * {@code %what%} 换成 {@code chat}。否则，若发送者所在世界的
     * {@code regions.cancel-chat-without-recipients} 为 {@code true}，
     * 且当前在线玩家里没有人能收到，也返回 {@code false}，这时不另发拒绝提示。
     * 其余情况返回 {@code true}，收不到的玩家在真正下发时被跳过。</p>
     *
     * @param message 待广播的聊天
     * @param sender 发送者
     * @param boundChatType 聊天类型
     * @return 可以广播时返回 {@code true}
     */
    public static boolean allowOutgoingChat(PlayerChatMessage message, ServerPlayer sender, ChatType.Bound boundChatType) {
        try {
            if (!allowSend(sender)) {
                tell(sender, "chat");
                return false;
            }
            FabricWorldConfiguration config = configuration(sender);
            return config == null || !config.regionCancelEmptyChatEvents || anyRecipient();
        } catch (RuntimeException e) {
            return true;
        }
    }

    /**
     * 这个玩家能否收到一条玩家聊天。
     *
     * <p>只在 {@code receive-chat} 显式为拒绝时返回 {@code false}。发送者自己也是收件人，
     * 所以拒绝后看不到自己的发言。</p>
     *
     * @param player 收件人
     * @return 可以收到时返回 {@code true}
     */
    public static boolean allowReceive(ServerPlayer player) {
        return !denied(player, Flags.RECEIVE_CHAT);
    }

    /**
     * 这个玩家能否执行刚输入的命令。
     *
     * <p>不能执行时返回 {@code false}，并给该玩家发 {@code deny-message}，
     * {@code %what%} 换成 {@code use that command}。平台或区域数据还没就绪时返回 {@code true}。</p>
     *
     * @param player 执行命令的玩家
     * @param commandString 去掉前导斜杠后的命令文本
     * @return 可以执行时返回 {@code true}
     */
    public static boolean allowCommand(ServerPlayer player, String commandString) {
        if (commandString == null || !commandDenied(player, commandString)) {
            return true;
        }
        tell(player, "use that command");
        return false;
    }

    private static boolean allowSend(ServerPlayer player) {
        return !denied(player, Flags.SEND_CHAT);
    }

    private static boolean denied(ServerPlayer player, StateFlag flag) {
        try {
            FabricWorldConfiguration config = configuration(player);
            World world = FabricWorlds.of(player);
            if (config == null || world == null || !config.useRegions) {
                return false;
            }
            LocalPlayer localPlayer = FabricPlayer.wrap(player);
            if (FabricWorldGuardPlatform.instance().getSessionManager().hasBypass(localPlayer, world)) {
                return false;
            }
            RegionQuery query = FabricWorldGuardPlatform.instance().getRegionContainer().createQuery();
            return query.queryState(location(player, world), localPlayer, flag) == StateFlag.State.DENY;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean commandDenied(ServerPlayer player, String commandString) {
        try {
            FabricWorldConfiguration config = configuration(player);
            World world = FabricWorlds.of(player);
            if (config == null || world == null || !config.useRegions) {
                return false;
            }
            LocalPlayer localPlayer = FabricPlayer.wrap(player);
            if (FabricWorldGuardPlatform.instance().getSessionManager().hasBypass(localPlayer, world)) {
                return false;
            }
            RegionQuery query = FabricWorldGuardPlatform.instance().getRegionContainer().createQuery();
            Location location = location(player, world);
            Set<String> allowed = query.queryValue(location, localPlayer, Flags.ALLOWED_CMDS);
            Set<String> blocked = query.queryValue(location, localPlayer, Flags.BLOCKED_CMDS);
            String text = commandString.startsWith("/") ? commandString : "/" + commandString;
            // 单个 CommandFilter 在白名单命中时会清掉黑名单结果。两份名单都要生效，所以分开测。
            if (allowed != null && !allowed.isEmpty() && !new CommandFilter(allowed, null).apply(text)) {
                return true;
            }
            return blocked != null && !blocked.isEmpty() && !new CommandFilter(null, blocked).apply(text);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean anyRecipient() {
        MinecraftServer server = FabricWorldGuardPlatform.currentServer();
        if (server == null) {
            return true;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (allowReceive(player)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    private static void tell(ServerPlayer player, String what) {
        try {
            World world = FabricWorlds.of(player);
            if (world == null) {
                return;
            }
            LocalPlayer localPlayer = FabricPlayer.wrap(player);
            String message = FabricWorldGuardPlatform.instance().getRegionContainer().createQuery()
                    .queryValue(location(player, world), localPlayer, Flags.DENY_MESSAGE);
            if (message == null || message.isEmpty()) {
                return;
            }
            String formatted = WorldGuard.getInstance().getPlatform().getMatcher().replaceMacros(localPlayer, message);
            formatted = CommandUtils.replaceColorMacros(formatted);
            localPlayer.printRaw(formatted.replace("%what%", what));
        } catch (RuntimeException ignored) {
            // 拒绝已经成立，提示失败不再改判定。
        }
    }

    private static FabricWorldConfiguration configuration(ServerPlayer player) {
        World world = FabricWorlds.of(player);
        if (world == null) {
            return null;
        }
        return FabricWorldGuardPlatform.instance().getConfigurationManager().get(world);
    }

    private static Location location(ServerPlayer player, World world) {
        return new Location(world, player.getX(), player.getY(), player.getZ());
    }
}
