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
import com.sk89q.worldguard.protection.association.DelayedRegionOverlapAssociation;
import com.sk89q.worldguard.protection.association.RegionAssociable;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import com.sk89q.worldguard.fabric.util.FabricFakePlayers;
import net.astrorbits.worldguard.dynamics.SectionUpdateCache;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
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
     * @return 是否拒绝。{@code regions.fake-player-build-override} 为 true 时，假人不拒绝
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
            if (player != null && config.fakePlayerBuildOverride && FabricFakePlayers.isFakePlayer(player)) {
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
     * 过滤爆炸将要破坏的方块列表，并按来源决定是否整次取消破块。
     *
     * <p>暂停期间，待破坏列表非空时清空整份列表。粒子出现在爆炸来源的位置；没有来源时用列表第一格。
     * 火球、风弹、凋灵和凋灵头颅在「不产生爆炸」时清空列表；整次爆炸是否取消由
     * {@link #cancelExplosionEntirely} 决定。只禁止破块的配置也清空列表。实体是否受伤
     * 由 {@link #cancelExplosionEntityDamage} 决定：区域未启用时不取消；
     * {@code regions.explosion-flags-block-entity-damage} 为 false 时，只有烟花的
     * {@code firework-damage} 为拒绝才取消。区域启用时，方块要让 {@code block-break}
     * 的 {@code testBuild} 通过，来源爆炸 flag 还要不是拒绝；爆炸 flag 未设置不算拒绝。
     * 来源不明的爆炸使用 {@code other-explosion}。
     * {@code regions.nether-portal-protection} 为 {@code true} 时，下界传送门方块先从列表里拿掉，
     * 与区域是否启用无关。</p>
     *
     * @param level     服务端世界
     * @param source    爆炸来源实体，可能为 {@code null}
     * @param positions 待破坏的方块坐标列表，原地修改
     */
    public static void filterExplosionBlocks(ServerLevel level, @Nullable Entity source, List<BlockPos> positions) {
        if (positions.isEmpty() || !isReady()) {
            return;
        }
        try {
            if (com.sk89q.worldguard.fabric.util.FabricWorldRules.activityHalted()) {
                BlockPos marker = source != null ? source.blockPosition() : positions.get(0);
                com.sk89q.worldguard.fabric.util.FabricWorldRules.showHalt(level, marker);
                positions.clear();
                return;
            }
            World world = toWorld(level);
            FabricWorldConfiguration config = worldConfig(world);
            if (config == null) {
                return;
            }
            if (config.regionNetherPortalProtection) {
                positions.removeIf(pos -> level.getBlockState(pos).is(Blocks.NETHER_PORTAL));
            }
            if (stopsExplosion(config, source) || stripsBlocks(config, source)) {
                positions.clear();
                return;
            }
            if (!config.useRegions) {
                return;
            }
            StateFlag[] flags = explosionFlags(source);
            RegionQuery query = query();
            positions.removeIf(pos -> {
                Location location = at(world, pos);
                if (!query.testBuild(location, NON_MEMBER, Flags.BLOCK_BREAK)) {
                    return true;
                }
                return flags.length > 0 && query.queryState(location, NON_MEMBER, flags) == StateFlag.State.DENY;
            });
        } catch (RuntimeException ignored) {
            // 判定失败时保留原列表，等价于放行。
        }
    }

    /**
     * 这次爆炸是否应整段取消，使方块、引火和实体伤害都不发生。
     *
     * <p>只覆盖写明「不产生爆炸」的配置：火球、风弹、凋灵、凋灵头颅，方块、引火和实体伤害都不发生。
     * TNT、苦力怕和其它爆炸的对应配置清空同一份方块列表，破块和点火都不会发生，实体伤害不因此取消。</p>
     *
     * @param level  服务端世界
     * @param source 爆炸来源实体，可能为 {@code null}
     * @return 是否取消整次爆炸
     */
    public static boolean cancelExplosionEntirely(ServerLevel level, @Nullable Entity source) {
        if (!isReady() || source == null) {
            return false;
        }
        try {
            FabricWorldConfiguration config = worldConfig(toWorld(level));
            return config != null && stopsExplosion(config, source);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 爆炸 flag 拒绝时，是否同时取消这次爆炸对实体的伤害。
     *
     * <p>{@code regions.explosion-flags-block-entity-damage} 为 {@code true} 时，
     * 爆炸中心或任一受影响方块上的来源 flag 为拒绝，就取消实体伤害。
     * 烟花的 {@code firework-damage} 无论该配置是否打开，拒绝都会取消烟花伤害。
     * 方块列表在调用时仍是过滤前的完整列表。</p>
     *
     * @param level     服务端世界
     * @param source    爆炸来源实体，可能为 {@code null}
     * @param center    爆炸中心
     * @param positions 可能被破坏的方块
     * @return 是否取消实体伤害
     */
    public static boolean cancelExplosionEntityDamage(ServerLevel level, @Nullable Entity source, Vec3 center,
                                                      List<BlockPos> positions) {
        if (!isReady()) {
            return false;
        }
        try {
            World world = toWorld(level);
            FabricWorldConfiguration config = worldConfig(world);
            if (config == null || !config.useRegions) {
                return false;
            }
            StateFlag[] flags = explosionFlags(source);
            if (flags.length == 0) {
                return false;
            }
            boolean firework = source != null && source.getType() == EntityTypes.FIREWORK_ROCKET;
            if (!config.explosionFlagCancellation && !firework) {
                return false;
            }
            RegionQuery query = query();
            if (explosionDenied(query, world, BlockPos.containing(center), flags)) {
                return true;
            }
            for (BlockPos pos : positions) {
                if (explosionDenied(query, world, pos, flags)) {
                    return true;
                }
            }
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 来源对应的「不产生爆炸」配置是否打开。
     *
     * @param config 世界配置
     * @param source 爆炸来源
     * @return 是否整次取消
     */
    private static boolean stopsExplosion(FabricWorldConfiguration config, @Nullable Entity source) {
        if (source == null) {
            return false;
        }
        var type = source.getType();
        if (type == EntityTypes.WIND_CHARGE || type == EntityTypes.BREEZE_WIND_CHARGE) {
            return config.blockWindChargeExplosions;
        }
        if (type == EntityTypes.WITHER) {
            return config.blockWitherExplosions;
        }
        if (type == EntityTypes.WITHER_SKULL) {
            return config.blockWitherSkullExplosions;
        }
        if (type == EntityTypes.FIREBALL || type == EntityTypes.SMALL_FIREBALL || type == EntityTypes.DRAGON_FIREBALL) {
            return config.blockFireballExplosions;
        }
        return false;
    }

    /**
     * 来源是否只应失去破块、仍可伤害实体。
     *
     * @param config 世界配置
     * @param source 爆炸来源，{@code null} 视为其它爆炸
     * @return 是否清空方块列表
     */
    private static boolean stripsBlocks(FabricWorldConfiguration config, @Nullable Entity source) {
        if (source == null) {
            return config.blockOtherExplosions;
        }
        var type = source.getType();
        if (type == EntityTypes.TNT || type == EntityTypes.TNT_MINECART) {
            return config.blockTNTExplosions || config.blockTNTBlockDamage;
        }
        if (type == EntityTypes.CREEPER) {
            return config.blockCreeperExplosions || config.blockCreeperBlockDamage;
        }
        if (type == EntityTypes.WITHER) {
            return config.blockWitherBlockDamage;
        }
        if (type == EntityTypes.WITHER_SKULL) {
            return config.blockWitherSkullBlockDamage;
        }
        if (type == EntityTypes.FIREBALL || type == EntityTypes.SMALL_FIREBALL || type == EntityTypes.DRAGON_FIREBALL) {
            return config.blockFireballBlockDamage;
        }
        if (type == EntityTypes.WIND_CHARGE || type == EntityTypes.BREEZE_WIND_CHARGE
                || type == EntityTypes.FIREWORK_ROCKET) {
            return false;
        }
        return config.blockOtherExplosions;
    }

    /**
     * 按爆炸来源选择区域 flag。旋风人风弹同时受风弹与旋风人风弹两个 flag 约束。
     *
     * @param source 爆炸来源，{@code null} 时使用其它爆炸
     * @return 要查询的 flag。小型火球和末影龙火球没有单独的爆炸 flag，返回空数组
     */
    private static StateFlag[] explosionFlags(@Nullable Entity source) {
        if (source == null) {
            return new StateFlag[]{Flags.OTHER_EXPLOSION};
        }
        var type = source.getType();
        if (type == EntityTypes.TNT || type == EntityTypes.TNT_MINECART) {
            return new StateFlag[]{Flags.TNT};
        }
        if (type == EntityTypes.CREEPER) {
            return new StateFlag[]{Flags.CREEPER_EXPLOSION};
        }
        if (type == EntityTypes.FIREWORK_ROCKET) {
            return new StateFlag[]{Flags.FIREWORK_DAMAGE};
        }
        if (type == EntityTypes.BREEZE_WIND_CHARGE) {
            return new StateFlag[]{Flags.WIND_CHARGE_BURST, Flags.BREEZE_WIND_CHARGE};
        }
        if (type == EntityTypes.WIND_CHARGE) {
            return new StateFlag[]{Flags.WIND_CHARGE_BURST};
        }
        if (type == EntityTypes.FIREBALL) {
            return new StateFlag[]{Flags.GHAST_FIREBALL};
        }
        if (type == EntityTypes.WITHER || type == EntityTypes.WITHER_SKULL) {
            return new StateFlag[]{Flags.WITHER_DAMAGE};
        }
        if (type == EntityTypes.SMALL_FIREBALL || type == EntityTypes.DRAGON_FIREBALL) {
            return new StateFlag[0];
        }
        return new StateFlag[]{Flags.OTHER_EXPLOSION};
    }

    /**
     * 该方块上的爆炸 flag 是否为拒绝。
     *
     * @param query 区域查询
     * @param world 世界
     * @param pos   方块坐标
     * @param flags 来源 flag
     * @return 是否拒绝
     */
    private static boolean explosionDenied(RegionQuery query, World world, BlockPos pos, StateFlag[] flags) {
        return query.queryState(at(world, pos), NON_MEMBER, flags) == StateFlag.State.DENY;
    }

    /**
     * 判断活塞是否应被拒绝移动。
     *
     * <p>活塞底座的 {@code pistons} 有效拒绝时，整个移动不开始。有效允许时，
     * 先用原版的结构解析器算出真正会移动与被破坏的方块，再检查两类位置：被推
     * 方块的<b>目标位置</b>（是否推入保护区）与<b>被破坏的方块</b>（是否拆掉保护
     * 区内的方块）。被推方块的原始位置不单独检查，区域保护仅按目标位置以及会被破坏
     * 的方块位置判定。被推方块的目标位置需通过 {@code build} 与
     * {@code block-place} 检查，被破坏的方块需通过 {@code build} 与
     * {@code block-break} 检查；两者还都要求 {@code pistons} 不是明确的拒绝值。
     * {@code pistons} 的默认值为允许，未设置时不会覆盖 {@code build} 的区域保护。</p>
     *
     * <p>目标位置的检查以活塞底座所在区域为来源，按非玩家区域重叠关联判定：目标区域与来源区域
     * 相同或为其子区域时按所有者判定；来源为空且目标为全局区域、或目标区域或其祖先区域的有效
     * {@code nonplayer-protection-domains} 与来源区域有交集时同样按所有者判定；其余情况按非成员
     * 判定。开启 {@code protection.use-max-priority-association} 时，重叠判定只考虑最高优先级的
     * 来源区域。活塞按所有者参与 {@code build}、{@code block-place}、{@code block-break} 与
     * {@code pistons} 判定。</p>
     *
     * <p>调用时原版已按当前动作处理完活塞头：伸出时活塞头尚未生成，收回时活塞头已被移除。
     * 这样解析器看到的世界和原版实际移动时看到的一致。</p>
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
            if (SectionUpdateCache.denies(level, pistonPos, Flags.PISTONS)) {
                return true;
            }

            PistonStructureResolver resolver = new PistonStructureResolver(level, pistonPos, direction, extending);
            if (!resolver.resolve()) {
                return false;
            }

            RegionQuery query = query();
            RegionAssociable associable = new DelayedRegionOverlapAssociation(
                    query, at(world, pistonPos), config.useMaxPriorityAssociation);
            Direction pushDirection = extending ? direction : direction.getOpposite();
            for (BlockPos pos : resolver.getToPush()) {
                if (deniesPistonTarget(query, world, pos.relative(pushDirection), Flags.BLOCK_PLACE, associable)) {
                    return true;
                }
            }
            for (BlockPos pos : resolver.getToDestroy()) {
                if (deniesPistonTarget(query, world, pos, Flags.BLOCK_BREAK, associable)) {
                    return true;
                }
            }
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 判断活塞在指定位置移动方块是否被区域规则拒绝。
     *
     * <p>位置需通过 {@code build} 与 {@code buildFlag} 检查，且 {@code pistons}
     * 不能是明确的拒绝值；{@code pistons} 未设置时按允许处理，不会覆盖区域保护。</p>
     *
     * @param query      区域查询
     * @param world      世界
     * @param pos        被改变世界的位置
     * @param buildFlag  与操作对应的标志，移动方块时是 {@code block-place}，破坏方块时是 {@code block-break}
     * @param associable 区域关联者，用于按活塞底座所在区域确定成员身份
     * @return 是否拒绝
     */
    private static boolean deniesPistonTarget(RegionQuery query, World world, BlockPos pos, StateFlag buildFlag,
                                              RegionAssociable associable) {
        Location location = at(world, pos);
        return !query.testBuild(location, associable, Flags.BUILD, buildFlag)
                || query.queryState(location, associable, Flags.PISTONS) == StateFlag.State.DENY;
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
