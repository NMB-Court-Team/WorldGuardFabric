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

import com.google.common.collect.ImmutableList;
import com.sk89q.worldguard.util.profile.Profile;
import com.sk89q.worldguard.util.profile.resolver.ProfileService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 只查询在线玩家的 {@link ProfileService}，用于离线模式服务器上避免依赖 Mojang API。
 *
 * <p>未命中的查询返回空结果，链式组合时会回落到 HTTP 服务（如果网络可用）。</p>
 */
public class FabricOnlineProfileService implements ProfileService {

    @Override
    public int getIdealRequestLimit() {
        return 1;
    }

    @Override
    public Profile findByName(String name) throws IOException, InterruptedException {
        for (ServerPlayer player : onlinePlayers()) {
            if (player.getGameProfile().name().equalsIgnoreCase(name)) {
                return toProfile(player);
            }
        }
        return null;
    }

    @Override
    public ImmutableList<Profile> findAllByName(Iterable<String> names) throws IOException, InterruptedException {
        List<Profile> found = new ArrayList<>();
        for (String name : names) {
            Profile profile = findByName(name);
            if (profile != null) {
                found.add(profile);
            }
        }
        return ImmutableList.copyOf(found);
    }

    @Override
    public void findAllByName(Iterable<String> names, Predicate<Profile> consumer)
            throws IOException, InterruptedException {
        for (String name : names) {
            Profile profile = findByName(name);
            if (profile != null && consumer.test(profile)) {
                return;
            }
        }
    }

    @Override
    public Profile findByUuid(UUID uuid) throws IOException, InterruptedException {
        for (ServerPlayer player : onlinePlayers()) {
            if (player.getUUID().equals(uuid)) {
                return toProfile(player);
            }
        }
        return null;
    }

    @Override
    public ImmutableList<Profile> findAllByUuid(Iterable<UUID> uuids) throws IOException, InterruptedException {
        List<Profile> found = new ArrayList<>();
        for (UUID uuid : uuids) {
            Profile profile = findByUuid(uuid);
            if (profile != null) {
                found.add(profile);
            }
        }
        return ImmutableList.copyOf(found);
    }

    @Override
    public void findAllByUuid(Iterable<UUID> uuids, Predicate<Profile> consumer)
            throws IOException, InterruptedException {
        for (UUID uuid : uuids) {
            Profile profile = findByUuid(uuid);
            if (profile != null && consumer.test(profile)) {
                return;
            }
        }
    }

    private static List<ServerPlayer> onlinePlayers() {
        MinecraftServer server = FabricWorldGuardPlatform.currentServer();
        if (server == null) {
            return List.of();
        }
        return server.getPlayerList().getPlayers();
    }

    private static Profile toProfile(ServerPlayer player) {
        return new Profile(player.getUUID(), player.getGameProfile().name());
    }
}
