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
import com.sk89q.worldguard.config.WorldConfiguration;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.SignText;

/**
 * 基于告示牌的箱子保护。
 *
 * <p>正面第一行是 {@code [Lock]} 时，这块告示牌保护它周围的箱子。
 * 第二到第四行写着的玩家可以打开。
 * {@code chest-protection.disable-off-check} 为 {@code true} 时不看牌子朝向。
 * 为 {@code false} 时，墙上的告示牌必须贴在箱子、陷阱箱、发射器、投掷器或熔炉上，
 * 立着的告示牌必须正上方是这些方块，否则不保护。
 * 告示牌文本通过原版 {@link SignBlockEntity} 读取。</p>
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
        WorldConfiguration config = FabricWorldGuardPlatform.instance().getConfigurationManager().get(world);
        if (config != null && !config.disableSignChestProtectionCheck && !facesChest(level, pos)) {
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

    /**
     * 告示牌是否朝向可保护的容器。
     *
     * <p>墙上的告示牌看它贴着的那一格。立着的告示牌看正上方。
     * 容器是箱子、陷阱箱、发射器、投掷器或熔炉。</p>
     *
     * @param level 世界
     * @param pos 告示牌位置
     * @return 朝向这些容器时返回 {@code true}
     */
    private static boolean facesChest(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof WallSignBlock) {
            Direction facing = state.getValue(WallSignBlock.FACING);
            return isChestBlock(level, pos.relative(facing.getOpposite()));
        }
        return isChestBlock(level, pos.above());
    }

    /**
     * 这一格是否是告示牌保护认的容器。
     *
     * @param level 世界
     * @param pos 要检查的位置
     * @return 是箱子、陷阱箱、发射器、投掷器或熔炉时返回 {@code true}
     */
    private static boolean isChestBlock(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(Blocks.CHEST)
                || state.is(Blocks.TRAPPED_CHEST)
                || state.is(Blocks.DISPENSER)
                || state.is(Blocks.DROPPER)
                || state.is(Blocks.FURNACE);
    }
}
