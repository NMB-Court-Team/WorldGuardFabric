package com.sk89q.worldguard.fabric.util;

import com.sk89q.worldedit.util.Location;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.config.WorldConfiguration;
import com.sk89q.worldguard.fabric.FabricPlayer;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.domains.Association;
import com.sk89q.worldguard.protection.association.Associables;
import com.sk89q.worldguard.protection.association.RegionAssociable;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.WeatherData;

/**
 * 世界规则与方块类 flag 的判定入口，供 Mixin 调用。
 *
 * <p>所有方法在平台未装配、世界未加载或查询异常时一律返回 {@code false}（放行），
 * 避免保护逻辑把服务端正常推进的刻卡住。</p>
 */
public final class FabricWorldRules {

    private FabricWorldRules() {
    }

    /**
     * 判断是否应阻止火焰向周围蔓延。
     *
     * @param level 世界
     * @param pos 火焰所在位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyFireSpread(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.disableFireSpread) {
            return true;
        }
        return queryState(level, pos, Flags.FIRE_SPREAD) == StateFlag.State.DENY;
    }

    /**
     * 判断是否应阻止岩浆点燃周围的方块。
     *
     * @param level 世界
     * @param pos 岩浆所在位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyLavaFire(Level level, BlockPos pos) {
        return queryState(level, pos, Flags.LAVA_FIRE) == StateFlag.State.DENY;
    }

    /**
     * 判断玩家是否可以用打火石点火。
     *
     * @param level 世界
     * @param pos 点火位置
     * @param player 玩家，可能为 {@code null}
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyLighter(Level level, BlockPos pos, Player player) {
        if (config(level) == null) {
            return false;
        }
        LocalPlayer localPlayer = player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                ? FabricPlayer.wrap(serverPlayer)
                : null;
        RegionQuery query = query();
        if (query == null) {
            return false;
        }
        try {
            if (localPlayer != null) {
                return !query.testBuild(location(level, pos), localPlayer, Flags.BUILD, Flags.LIGHTER);
            }
            return !query.testBuild(location(level, pos), (RegionAssociable) null, Flags.BUILD, Flags.LIGHTER);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 判断液体是否可以在该位置继续流动。
     *
     * @param level 世界
     * @param pos 液体位置
     * @param lava 是否为岩浆
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyLiquidFlow(Level level, BlockPos pos, boolean lava) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (!config.checkLiquidFlow) {
            return false;
        }
        StateFlag flag = lava ? Flags.LAVA_FLOW : Flags.WATER_FLOW;
        return queryState(level, pos, flag) == StateFlag.State.DENY;
    }

    /**
     * 判断是否应阻止该位置的结冰。
     *
     * @param level 世界
     * @param pos 将要变成冰的位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyIceForm(Level level, BlockPos pos) {
        return queryState(level, pos, Flags.ICE_FORM) == StateFlag.State.DENY;
    }

    /**
     * 判断是否应阻止该位置的积雪。
     *
     * @param level 世界
     * @param pos 将要落雪的位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denySnowFall(Level level, BlockPos pos) {
        return queryState(level, pos, Flags.SNOW_FALL) == StateFlag.State.DENY;
    }

    /**
     * 判断是否应阻止该位置的树叶凋零。
     *
     * @param level 世界
     * @param pos 树叶位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyLeafDecay(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.disableLeafDecay) {
            return true;
        }
        return queryState(level, pos, Flags.LEAF_DECAY) == StateFlag.State.DENY;
    }

    /**
     * 判断是否应阻止该位置的草方块蔓延。
     *
     * @param level 世界
     * @param pos 草方块位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyGrassGrowth(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.disableGrassGrowth) {
            return true;
        }
        return queryState(level, pos, Flags.GRASS_SPREAD) == StateFlag.State.DENY;
    }

    /**
     * 判断是否应阻止该位置的冰融化。
     *
     * @param level 世界
     * @param pos 冰所在位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyIceMelt(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.disableIceMelting) {
            return true;
        }
        return queryState(level, pos, Flags.ICE_MELT) == StateFlag.State.DENY;
    }

    /**
     * 判断是否应阻止该位置的积雪融化。
     *
     * @param level 世界
     * @param pos 雪所在位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denySnowMelt(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.disableSnowMelting) {
            return true;
        }
        return queryState(level, pos, Flags.SNOW_MELT) == StateFlag.State.DENY;
    }

    /**
     * 判断是否应阻止该位置的作物生长。
     *
     * @param level 世界
     * @param pos 作物位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyCropGrowth(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.disableCropGrowth) {
            return true;
        }
        return queryState(level, pos, Flags.CROP_GROWTH) == StateFlag.State.DENY;
    }

    /**
     * 判断是否应阻止该位置的藤蔓生长。
     *
     * @param level 世界
     * @param pos 藤蔓位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyVineGrowth(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.disableVineGrowth) {
            return true;
        }
        return queryState(level, pos, Flags.VINE_GROWTH) == StateFlag.State.DENY;
    }

    /**
     * 判断是否应阻止该位置的紫水晶生长。
     *
     * <p>先看全局开关 {@code disable-rock-growth}，再看区域的 {@code rock-growth} flag。</p>
     *
     * @param level 世界
     * @param pos 紫水晶块位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyRockGrowth(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.disableRockGrowth) {
            return true;
        }
        return queryState(level, pos, Flags.ROCK_GROWTH) == StateFlag.State.DENY;
    }

    /**
     * 判断是否应阻止玩家拾取地面物品。
     *
     * @param level 世界
     * @param player 拾取者
     * @param pos 物品位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyItemPickup(ServerLevel level, Player player, BlockPos pos) {
        return !testStateAtPlayer(level, player, pos, Flags.ITEM_PICKUP);
    }

    /**
     * 判断是否应阻止玩家拾取经验球。
     *
     * @param level 世界
     * @param player 拾取者
     * @param pos 经验球位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyExpPickup(ServerLevel level, Player player, BlockPos pos) {
        return !testStateAtPlayer(level, player, pos, Flags.EXP_DROPS);
    }

    /**
     * 判断是否应阻止玩家丢弃物品。
     *
     * @param level 世界
     * @param player 丢弃者
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyItemDrop(ServerLevel level, Player player) {
        return !testStateAtPlayer(level, player, player.blockPosition(), Flags.ITEM_DROP);
    }

    /**
     * 判断是否应阻止实体改动方块，对应上游的 {@code EntityChangeBlockEvent}。
     *
     * <p>26.2 没有对应的独立事件，这里挂在 {@code Entity#mayInteract} 上。该钩子的
     * 调用点有限：经 {@code Projectile#mayInteract} 转发的 TNT、营火、紫颂花、饰纹陶罐与
     * 滴水石，以及着火实体在炼药锅、细雪里灭火；末影人搬方块、凋灵破坏方块等专用逻辑
     * 不经过它。</p>
     *
     * @param entity 发起改动的实体
     * @param level 世界
     * @param pos 目标方块位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyBlockModify(Entity entity, ServerLevel level, BlockPos pos) {
        if (config(level) == null) {
            return false;
        }
        RegionQuery query = query();
        if (query == null) {
            return false;
        }
        try {
            RegionAssociable associable = entity instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                    ? FabricPlayer.wrap(serverPlayer)
                    : Associables.constant(Association.NON_MEMBER);
            return !query.testBuild(location(level, pos), associable, Flags.BUILD, Flags.BLOCK_PLACE);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 判断是否应阻止该玩家的饥饿消耗。
     *
     * @param level 世界
     * @param player 玩家
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyHungerDrain(ServerLevel level, Player player) {
        if (config(level) == null) {
            return false;
        }
        RegionQuery query = query();
        if (query == null) {
            return false;
        }
        try {
            if (!(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)) {
                return false;
            }
            LocalPlayer localPlayer = FabricPlayer.wrap(serverPlayer);
            return !query.testState(location(level, player.blockPosition()), localPlayer, Flags.HUNGER_DRAIN);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 应用世界级天气规则，必要时接管原版的天气推进。
     *
     * @param level 世界
     * @return 已经接管并需要跳过原版推进时返回 {@code true}
     */
    public static boolean applyWeatherRules(ServerLevel level) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (!config.disableWeather && !config.disableThunder
                && !config.alwaysRaining && !config.alwaysThundering) {
            return false;
        }

        WeatherData data = level.getWeatherData();
        boolean wasRaining = level.isRaining();
        boolean wasThundering = level.isThundering();

        // 先算出目标状态：禁止天气时压成晴天，常雨/常雷优先，其余保持现状。
        boolean targetRaining = config.alwaysRaining || config.alwaysThundering;
        if (!targetRaining && !config.disableWeather) {
            targetRaining = wasRaining;
        }
        boolean targetThundering = config.alwaysThundering;
        if (config.disableThunder && !config.alwaysThundering) {
            targetThundering = false;
        }
        data.setRaining(targetRaining);
        data.setThundering(targetThundering);
        if (targetRaining) {
            data.setClearWeatherTime(0);
        }

        // 同步客户端显示；原版推进被接管，因此这里自己广播变化。
        level.setRainLevel(targetRaining ? 1.0F : 0.0F);
        level.setThunderLevel(targetThundering ? 1.0F : 0.0F);
        if (wasRaining != targetRaining) {
            level.getServer().getPlayerList().broadcastAll(new ClientboundGameEventPacket(
                    targetRaining ? ClientboundGameEventPacket.START_RAINING : ClientboundGameEventPacket.STOP_RAINING,
                    0.0F), level.dimension());
            level.getServer().getPlayerList().broadcastAll(new ClientboundGameEventPacket(
                    ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, level.getRainLevel(1.0F)), level.dimension());
        }
        if (wasThundering != targetThundering) {
            level.getServer().getPlayerList().broadcastAll(new ClientboundGameEventPacket(
                    ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, level.getThunderLevel(1.0F)), level.dimension());
        }
        return true;
    }

    private static boolean testStateAtPlayer(ServerLevel level, Player player, BlockPos pos, StateFlag flag) {
        RegionQuery query = query();
        if (query == null) {
            return true;
        }
        try {
            if (!(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)) {
                return true;
            }
            LocalPlayer localPlayer = FabricPlayer.wrap(serverPlayer);
            return query.testState(location(level, pos), localPlayer, flag);
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static WorldConfiguration config(Level level) {
        try {
            if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
                return null;
            }
            com.sk89q.worldedit.world.World world = FabricWorlds.of(level);
            return world == null ? null : platform.getConfigurationManager().get(world);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static RegionQuery query() {
        try {
            if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
                return null;
            }
            return platform.getRegionContainer().createQuery();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static StateFlag.State queryState(Level level, BlockPos pos, StateFlag flag) {
        RegionQuery query = query();
        if (query == null) {
            return null;
        }
        try {
            return query.queryState(location(level, pos), (RegionAssociable) null, flag);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Location location(Level level, BlockPos pos) {
        com.sk89q.worldedit.world.World world = FabricWorlds.of(level);
        return new Location(world, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
    }
}
