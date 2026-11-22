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

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.domains.Association;
import com.sk89q.worldguard.protection.association.Associables;
import com.sk89q.worldguard.protection.association.RegionAssociable;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonStructureResolver;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 供 Mixin 调用的保护判定集合。
 *
 * <p>Mixin 里只做「回调 → 调用本类 → 取消」，所有区域查询与异常兜底都集中在这里，
 * 既避免在字节码注入代码里写大段逻辑，也方便在没有 Mixin 的环境里单测这些判定。</p>
 *
 * <p>所有方法在区域功能尚未装配完成时一律返回「允许」，因为启动早期（以及服务端
 * 停止过程中）区域数据不可用，此时拒绝会误伤世界加载与关服落盘。</p>
 */
@SuppressWarnings("unused")
public final class FabricProtectionChecks {

    private static final RegionAssociable NON_MEMBER = Associables.constant(Association.NON_MEMBER);

    private FabricProtectionChecks() {
    }

    /**
     * 判断某个方块放置是否应被拒绝。
     *
     * @param level  世界
     * @param pos    放置位置
     * @param player 放置者，非玩家放置时为 {@code null}
     * @return 是否拒绝
     */
    public static boolean denyBlockPlace(Level level, BlockPos pos, @Nullable Player player) {
        if (level.isClientSide() || !isReady()) {
            return false;
        }
        try {
            World world = toWorld(level);
            FabricWorldConfiguration config = worldConfig(world);
            if (config == null || !config.useRegions) {
                return false;
            }
            RegionQuery query = query();
            RegionAssociable associable = NON_MEMBER;
            if (player instanceof ServerPlayer serverPlayer) {
                LocalPlayer localPlayer = FabricPlayer.wrap(serverPlayer);
                if (WorldGuard.getInstance().getPlatform().getSessionManager().hasBypass(localPlayer, world)) {
                    return false;
                }
                associable = localPlayer;
            }
            return !query.testBuild(at(world, pos), associable, Flags.BUILD, Flags.BLOCK_PLACE);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 过滤爆炸将要破坏的方块列表。
     *
     * <p>直接原地删除被拒绝的坐标：调用方随后只会对剩下的方块执行破坏与掉落，
     * 因此不需要取消整个爆炸（爆炸对实体的伤害仍然生效，与上游的按方块判定一致）。</p>
     *
     * @param level     服务端世界
     * @param source    爆炸来源实体，可能为 {@code null}
     * @param positions 待破坏的方块坐标列表
     */
    public static void filterExplosionBlocks(ServerLevel level, @Nullable Entity source, List<BlockPos> positions) {
        if (positions.isEmpty() || !isReady()) {
            return;
        }
        try {
            World world = toWorld(level);
            FabricWorldConfiguration config = worldConfig(world);
            if (config == null || !config.useRegions) {
                return;
            }

            boolean tnt = source != null
                    && (source.getType() == EntityTypes.TNT || source.getType() == EntityTypes.TNT_MINECART);
            boolean creeper = source != null && source.getType() == EntityTypes.CREEPER;

            if ((tnt && config.blockTNTExplosions)
                    || (creeper && config.blockCreeperExplosions)
                    || (!tnt && !creeper && config.blockOtherExplosions)) {
                positions.clear();
                return;
            }

            StateFlag specific = tnt ? Flags.TNT : creeper ? Flags.CREEPER_EXPLOSION : Flags.OTHER_EXPLOSION;
            RegionQuery query = query();
            positions.removeIf(pos -> !query.testBuild(at(world, pos), NON_MEMBER,
                    Flags.BUILD, Flags.BLOCK_BREAK, specific));
        } catch (RuntimeException ignored) {
            // 判定失败时保留原列表，等价于放行。
        }
    }

    /**
     * 判断活塞是否应被拒绝移动。
     *
     * <p>先用原版的结构解析器算出真正会移动与被破坏的方块，再检查两类位置：被推
     * 方块的<b>目标位置</b>（是否推入保护区）与<b>被破坏的方块</b>（是否拆掉保护
     * 区内的方块）。被推方块的原始位置不单独检查，因为它已经被玩家合法占用，真正
     * 改变世界的是目标位置。</p>
     *
     * @param level     世界
     * @param pistonPos 活塞底座坐标
     * @param direction 活塞朝向
     * @param extending 是否伸出
     * @return 是否拒绝
     */
    public static boolean denyPistonMove(Level level, BlockPos pistonPos, Direction direction, boolean extending) {
        if (level.isClientSide() || !isReady()) {
            return false;
        }
        try {
            World world = toWorld(level);
            FabricWorldConfiguration config = worldConfig(world);
            if (config == null || !config.useRegions) {
                return false;
            }

            PistonStructureResolver resolver = new PistonStructureResolver(level, pistonPos, direction, extending);
            if (!resolver.resolve()) {
                return false;
            }

            RegionQuery query = query();
            Direction pushDirection = extending ? direction : direction.getOpposite();
            for (BlockPos pos : resolver.getToPush()) {
                BlockPos destination = pos.relative(pushDirection);
                if (!query.testBuild(at(world, destination), NON_MEMBER,
                        Flags.BUILD, Flags.BLOCK_PLACE, Flags.PISTONS)) {
                    return true;
                }
            }
            for (BlockPos pos : resolver.getToDestroy()) {
                if (!query.testBuild(at(world, pos), NON_MEMBER,
                        Flags.BUILD, Flags.BLOCK_BREAK, Flags.PISTONS)) {
                    return true;
                }
            }
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 判断区域功能是否已经装配完成。
     *
     * @return 是否可用
     */
    private static boolean isReady() {
        try {
            return WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 把原版世界转成 WorldEdit 世界。
     *
     * @param level 原版世界
     * @return WorldEdit 世界
     */
    private static World toWorld(Level level) {
        return com.sk89q.worldedit.fabric.FabricAdapter.get().fromNativeWorld(level);
    }

    /**
     * 创建区域查询。
     *
     * @return 查询对象
     */
    private static RegionQuery query() {
        return FabricWorldGuardPlatform.instance().getRegionContainer().createQuery();
    }

    /**
     * 取得世界配置。
     *
     * @param world 世界
     * @return 世界配置，配置管理器尚未就绪时返回 {@code null}
     */
    @Nullable
    private static FabricWorldConfiguration worldConfig(World world) {
        FabricConfigurationManager manager = FabricWorldGuardPlatform.instance().getConfigurationManager();
        return manager == null ? null : manager.get(world);
    }

    /**
     * 构造方块中心位置。
     *
     * @param world 世界
     * @param pos   方块坐标
     * @return 位置
     */
    private static Location at(World world, BlockPos pos) {
        BlockVector3 vector = BlockVector3.at(pos.getX(), pos.getY(), pos.getZ());
        return new Location(world, vector.x() + 0.5, vector.y() + 0.5, vector.z() + 0.5);
    }
}
