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

package com.sk89q.worldguard.fabric.chest;

import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.chest.SignChestProtection;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;

/**
 * 基于告示牌的箱子保护。
 *
 * <p>读取告示牌正面的第一行，若为 {@code [Lock]} 则该告示牌上方/相邻的箱子受保护，
 * 只有名字出现在第二到第四行的玩家可以打开。与上游
 * {@code BukkitSignChestProtection} 的唯一区别是这里的告示牌文本通过原版
 * {@link SignBlockEntity} 读取，而不是 Bukkit 的 {@code Sign} 快照。</p>
 */
public class FabricSignChestProtection extends SignChestProtection {

    @Override
    public Boolean isProtectedSign(Location block, LocalPlayer player) {
        if (!(block.getExtent() instanceof World world)) {
            return null;
        }

        ServerLevel level = FabricWorldGuardPlatform.toNativeWorld(world);
        if (level == null) {
            return null;
        }

        BlockPos pos = new BlockPos(block.getBlockX(), block.getBlockY(), block.getBlockZ());
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!(blockEntity instanceof SignBlockEntity sign)) {
            return null;
        }

        SignText text = sign.getFrontText();
        if (!"[Lock]".equalsIgnoreCase(text.getMessage(0, false).getString().trim())) {
            return null;
        }

        // 没有玩家上下文时一律视为受保护。
        if (player == null) {
            return true;
        }

        String name = player.getName();
        for (int line = 1; line <= 3; line++) {
            if (name.equalsIgnoreCase(text.getMessage(line, false).getString().trim())) {
                return false;
            }
        }

        return true;
    }
}
