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

import com.sk89q.minecraft.util.commands.CommandException;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.coremc.internal.CoreMcCommandSender;
import com.sk89q.worldedit.coremc.internal.CoreMcPlatform;
import com.sk89q.worldedit.extension.platform.Actor;
import com.sk89q.worldedit.extension.platform.Capability;
import com.sk89q.worldedit.math.Vector3;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.internal.platform.StringMatcher;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 名字/世界匹配的 Fabric 实现，对应上游的 {@code BukkitStringMatcher}。
 */
public class FabricStringMatcher implements StringMatcher {

    private static List<? extends World> worlds() {
        return WorldEdit.getInstance().getPlatformManager().queryCapability(Capability.GAME_HOOKS).getWorlds();
    }

    @Override
    public World matchWorld(Actor sender, String filter) throws CommandException {
        List<? extends World> worlds = worlds();

        if (filter.charAt(0) == '#') {
            if (filter.equalsIgnoreCase("#main")) {
                if (worlds.isEmpty()) {
                    throw new CommandException("No worlds are loaded.");
                }
                return worlds.get(0);
            } else if (filter.equalsIgnoreCase("#normal")) {
                return firstWorldWithDimension(Level.OVERWORLD, "No normal world found.");
            } else if (filter.equalsIgnoreCase("#nether")) {
                return firstWorldWithDimension(Level.NETHER, "No nether world found.");
            } else if (filter.equalsIgnoreCase("#end")) {
                return firstWorldWithDimension(Level.END, "No end world found.");
            } else if (filter.startsWith("#player:")) {
                String[] parts = filter.split(":", 2);
                if (parts.length == 1 || parts[1].isEmpty()) {
                    throw new CommandException("Argument expected for #player.");
                }
                return matchPlayers(sender, parts[1]).iterator().next().getWorld();
            } else {
                throw new CommandException("Invalid identifier '" + filter + "'.");
            }
        }

        for (World world : worlds) {
            if (FabricRegionContainer.storageName(world).equals(filter)) {
                return world;
            }
        }

        throw new CommandException("No world by that exact name found.");
    }

    private static World firstWorldWithDimension(net.minecraft.resources.ResourceKey<Level> dimension, String message)
            throws CommandException {
        for (World world : worlds()) {
            ServerLevel level = FabricWorldGuardPlatform.toNativeWorld(world);
            if (level != null && level.dimension().equals(dimension)) {
                return world;
            }
        }
        throw new CommandException(message);
    }

    @Override
    public List<LocalPlayer> matchPlayerNames(String filter) {
        List<LocalPlayer> wgPlayers = onlinePlayers();
        filter = filter.toLowerCase(Locale.ROOT);

        if (filter.charAt(0) == '@' && filter.length() >= 2) {
            filter = filter.substring(1);

            for (LocalPlayer player : wgPlayers) {
                if (player.getName().equalsIgnoreCase(filter)) {
                    List<LocalPlayer> list = new ArrayList<>();
                    list.add(player);
                    return list;
                }
            }

            return new ArrayList<>();
        } else if (filter.charAt(0) == '*' && filter.length() >= 2) {
            filter = filter.substring(1);

            List<LocalPlayer> list = new ArrayList<>();
            for (LocalPlayer player : wgPlayers) {
                if (player.getName().toLowerCase(Locale.ROOT).contains(filter)) {
                    list.add(player);
                }
            }
            return list;
        } else {
            List<LocalPlayer> list = new ArrayList<>();
            for (LocalPlayer player : wgPlayers) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(filter)) {
                    list.add(player);
                }
            }
            return list;
        }
    }

    @Override
    public Iterable<? extends LocalPlayer> matchPlayers(Actor source, String filter) throws CommandException {
        List<LocalPlayer> wgPlayers = onlinePlayers();
        if (wgPlayers.isEmpty()) {
            throw new CommandException("No players matched query.");
        }

        if (filter.equals("*")) {
            return checkPlayerMatch(wgPlayers);
        }

        if (filter.charAt(0) == '#') {
            if (filter.equalsIgnoreCase("#world")) {
                LocalPlayer sourcePlayer = WorldGuard.getInstance().checkPlayer(source);
                World sourceWorld = sourcePlayer.getWorld();

                List<LocalPlayer> players = new ArrayList<>();
                for (LocalPlayer player : wgPlayers) {
                    if (player.getWorld().equals(sourceWorld)) {
                        players.add(player);
                    }
                }
                return checkPlayerMatch(players);
            } else if (filter.equalsIgnoreCase("#near")) {
                LocalPlayer sourcePlayer = WorldGuard.getInstance().checkPlayer(source);
                World sourceWorld = sourcePlayer.getWorld();
                Vector3 sourceVector = sourcePlayer.getLocation().toVector();

                List<LocalPlayer> players = new ArrayList<>();
                for (LocalPlayer player : wgPlayers) {
                    if (player.getWorld().equals(sourceWorld)
                            && player.getLocation().toVector().distanceSq(sourceVector) < 900) {
                        players.add(player);
                    }
                }
                return checkPlayerMatch(players);
            } else {
                throw new CommandException("Invalid group '" + filter + "'.");
            }
        }

        return checkPlayerMatch(matchPlayerNames(filter));
    }

    @Override
    public Actor matchPlayerOrConsole(Actor sender, String filter) throws CommandException {
        if (filter.equalsIgnoreCase("#console")
                || filter.equalsIgnoreCase("*console*")
                || filter.equalsIgnoreCase("!")) {
            MinecraftServer server = FabricWorldGuardPlatform.currentServer();
            if (server == null) {
                throw new CommandException("No server is running.");
            }
            return new CoreMcCommandSender(server.createCommandSourceStack());
        }

        return matchSinglePlayer(sender, filter);
    }

    @Override
    public World getWorldByName(String worldName) {
        for (World world : worlds()) {
            if (FabricRegionContainer.storageName(world).equals(worldName)) {
                return world;
            }
        }
        return null;
    }

    @Override
    public String replaceMacros(Actor sender, String message) {
        MinecraftServer server = FabricWorldGuardPlatform.currentServer();
        int online = server == null ? 0 : server.getPlayerList().getPlayerCount();

        message = message.replace("%name%", sender.getName());
        message = message.replace("%id%", sender.getUniqueId().toString());
        message = message.replace("%online%", String.valueOf(online));

        if (sender instanceof LocalPlayer player) {
            World world = player.getWorld();
            message = message.replace("%world%", FabricRegionContainer.storageName(world));
            message = message.replace("%health%", String.valueOf(player.getHealth()));
        }

        return message;
    }

    private static List<LocalPlayer> onlinePlayers() {
        MinecraftServer server = FabricWorldGuardPlatform.currentServer();
        List<LocalPlayer> players = new ArrayList<>();
        if (server == null) {
            return players;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            players.add(FabricPlayer.wrap(player));
        }
        return players;
    }
}
