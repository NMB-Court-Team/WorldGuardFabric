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

import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.config.ConfigurationManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 全局安全键 {@code security.deop-everyone-on-join} 与 {@code security.block-in-game-op-command}。
 *
 * <p>两个键默认都是 {@code false}。配置管理器尚未装入，或当前平台不是 Fabric 时，进服和 {@code /op} 保持原版行为。</p>
 */
public final class FabricSecurity {

    private static final Logger log = Logger.getLogger(FabricSecurity.class.getCanonicalName());

    private FabricSecurity() {
    }

    /**
     * 按 {@code security.deop-everyone-on-join} 在进服时把名单里的该玩家移出 OP 名单。
     *
     * <p>键为 {@code true} 且该玩家在 OP 名单里时，从名单移除。
     * 移出后若原版不再把该玩家当作 OP，{@code permissions()} 返回 {@code LevelBasedPermissionSet.ALL}，等级为 0，
     * {@link FabricPermissionsProvider#isOpLevel2(ServerPlayer)} 为 {@code false}。
     * 单人世界房主且该世界开启了命令时，移出后 {@code permissions()} 返回 {@code OWNER}。
     * 房主的世界没有开启命令时，即使允许其他人使用命令，移出后也不再被当作 OP，返回 {@code ALL}。
     * 非房主且允许所有人使用命令时，单人世界返回 {@code OWNER}，专用服返回 {@code operatorUserPermissions()}。
     * 后者的等级由 {@code op-permission-level} 决定，可以是 {@code ALL}。
     * 键为 {@code false}，配置尚未装入，或玩家本来就不在名单里时，不改名单，也不改等级。</p>
     *
     * @param player 刚进服的玩家
     */
    public static void deopOnJoin(ServerPlayer player) {
        ConfigurationManager config = globalConfig();
        if (config == null || !config.deopOnJoin || player == null) {
            return;
        }
        PlayerList list = player.level().getServer().getPlayerList();
        if (list.getOps().get(player.nameAndId()) == null) {
            return;
        }
        list.deop(player.nameAndId());
        log.log(Level.INFO, "Removed " + player.getGameProfile().name() + " from the operator list on join.");
    }

    /**
     * 按 {@code security.block-in-game-op-command} 拒绝玩家执行的 {@code /op}。
     *
     * <p>只拦截来源是玩家、且第一个词是 {@code op} 或 {@code minecraft:op} 的命令，大小写不敏感。
     * 键为 {@code true} 时给该玩家发送「游戏内不能使用 /op。」并返回 {@code true}，调用方应取消执行。
     * 权限等级和 OP 名单都不改。控制台，以及来源不是玩家的命令，返回 {@code false}。</p>
     *
     * @param source 命令来源
     * @param commandString 去掉前导斜杠后的命令文本
     * @return 需要取消这次执行时返回 {@code true}
     */
    public static boolean denyInGameOp(CommandSourceStack source, String commandString) {
        if (source == null || source.getPlayer() == null || !isOpCommand(commandString)) {
            return false;
        }
        ConfigurationManager config = globalConfig();
        if (config == null || !config.blockInGameOp) {
            return false;
        }
        source.sendFailure(Component.literal("游戏内不能使用 /op。"));
        return true;
    }

    private static boolean isOpCommand(String commandString) {
        if (commandString == null || commandString.isEmpty()) {
            return false;
        }
        String head = commandString.stripLeading();
        int space = head.indexOf(' ');
        if (space >= 0) {
            head = head.substring(0, space);
        }
        return head.equalsIgnoreCase("op") || head.equalsIgnoreCase("minecraft:op");
    }

    private static ConfigurationManager globalConfig() {
        if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
            return null;
        }
        return platform.getGlobalStateManager();
    }
}
