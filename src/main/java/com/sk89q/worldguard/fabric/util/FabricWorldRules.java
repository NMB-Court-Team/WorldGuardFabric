package com.sk89q.worldguard.fabric.util;

import com.sk89q.worldedit.util.Location;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.config.WorldConfiguration;
import com.sk89q.worldguard.fabric.FabricPlayer;
import com.sk89q.worldguard.fabric.FabricSessionManager;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import com.sk89q.worldguard.session.Session;
import com.sk89q.worldguard.session.handler.WaterBreathing;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.domains.Association;
import com.sk89q.worldguard.protection.association.Associables;
import com.sk89q.worldguard.protection.association.DelayedRegionOverlapAssociation;
import com.sk89q.worldguard.protection.association.RegionAssociable;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.astrorbits.worldguard.dynamics.BlockUpdateRules;
import net.astrorbits.worldguard.dynamics.SectionUpdateCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.saveddata.WeatherData;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * 世界规则与方块类 flag 的判定入口，供 Mixin 调用。
 *
 * <p>会取消行为的方法在平台未装配、世界未加载或查询异常时返回 {@code false}，表示不取消。
 * {@code allowsInteraction} 的 {@code false} 表示没有命中白名单，
 * {@code emitsBlockUseAtFeet} 的 {@code false} 表示这次不补发方块使用。</p>
 */
public final class FabricWorldRules {

    private FabricWorldRules() {
    }

    /**
     * 判断是否应阻止火焰向周围蔓延，以及这次要烧的方块被烧毁。
     *
     * <p>{@code /stopfire} 置位该世界的内存开关后，邻接可燃方块不会被烧毁或换成火，
     * 周围也不会按点燃概率出现新火。这次不显示边界粒子。
     * {@code /allowfire} 清掉该开关。暂停仍在时，火焰检查仍先按暂停拒绝。
     * {@code /wg reload} 会重建世界配置，这个内存开关回到未置位。
     * {@code /halt-activity} 的暂停对所有世界生效，并显示边界粒子。
     * {@code fire.disable-all-fire-spread} 为 {@code true} 时同样拦住烧毁和新火。
     * {@code fire.disable-fire-spread-blocks} 非空时，名单里的方块既不接火也不被烧毁。
     * 这两项与区域开关无关。名单之外看 {@code fire-spread} 的有效值，区域上没写时跟随 {@code random-ticks}。
     * 火自己变老和被雨熄灭不经过这里。</p>
     *
     * @param level 世界
     * @param pos 将被蔓延或烧毁的方块
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyFireSpread(Level level, BlockPos pos) {
        if (level == null || level.isClientSide()) {
            return false;
        }
        if (activityHalted()) {
            showHalt(level, pos);
            return true;
        }
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.fireSpreadDisableToggle || config.disableFireSpread) {
            return true;
        }
        if (listed(config.disableFireSpreadBlocks, level.getBlockState(pos))) {
            return true;
        }
        return SectionUpdateCache.denies(level, pos, Flags.FIRE_SPREAD);
    }

    /**
     * 判断是否应阻止岩浆点燃周围的方块。
     *
     * <p>{@code fire.disable-lava-fire-spread} 为 {@code true} 时全部拦住，与区域开关无关。
     * 否则看 {@code lava-fire} 的有效值，区域上没写时跟随 {@code random-ticks}。</p>
     *
     * @param level 世界
     * @param pos 岩浆所在位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyLavaFire(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.preventLavaFire) {
            return true;
        }
        return SectionUpdateCache.denies(level, pos, Flags.LAVA_FIRE);
    }

    /**
     * 判断玩家是否可以用打火石点火。
     *
     * <p>{@code ignition.block-lighter} 为 {@code true} 时全部拦住，与区域开关无关。
     * 否则仍按 {@code build} 和 {@code lighter} 判定。</p>
     *
     * @param level 世界
     * @param pos 点火位置
     * @param player 玩家，可能为 {@code null}
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyLighter(Level level, BlockPos pos, Player player) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.blockLighter) {
            return true;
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
     * <p>水看 {@code water-flow}，岩浆看 {@code lava-flow}。二者没写时跟随 {@code block-update}。
     * {@code regions.protect-against-liquid-flow} 和 {@code regions.high-frequency-flags} 不参与这次判断。
     * 整个世界都没人设置参与继承的方块动态开关时，快照按原版放行。
     * 拒绝按格子生效，边界段里没拒绝的格子仍会流动。</p>
     *
     * @param level 世界
     * @param pos 液体位置
     * @param lava 是否为岩浆
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyLiquidFlow(Level level, BlockPos pos, boolean lava) {
        StateFlag flag = lava ? Flags.LAVA_FLOW : Flags.WATER_FLOW;
        return SectionUpdateCache.denies(level, pos, flag);
    }

    /**
     * 判断是否应阻止该位置的结冰。
     *
     * <p>{@code dynamics.disable-ice-formation} 为 {@code true} 时全部拦住，与区域开关无关。
     * 否则看 {@code ice-form} 的有效值。自身有明确值时用自身。
     * 自身没写时跟随 {@code block-update}；这时若 {@code block-update} 不是拒绝，
     * 而 {@code random-ticks} 的有效值是拒绝，也不结冰。
     * 只把 {@code random-ticks} 设为允许，不会在 {@code block-update} 拒绝时重新结冰。霜冰不经过这里。</p>
     *
     * @param level 世界
     * @param pos 将要变成冰的位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyIceForm(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.disableIceFormation) {
            return true;
        }
        return SectionUpdateCache.denies(level, pos, Flags.ICE_FORM);
    }

    /**
     * 判断是否应阻止该位置的积雪。
     *
     * <p>{@code dynamics.disable-snow-formation} 为 {@code true} 时全部拦住，与区域开关无关。
     * {@code dynamics.snow-fall-blocks} 非空时，只有落点下方的方块在名单里才能积雪；空名单不按白名单限制。
     * 这两项都不成立时看 {@code snow-fall} 的有效值。自身有明确值时用自身。
     * 自身没写时跟随 {@code block-update}；这时若 {@code block-update} 不是拒绝，
     * 而 {@code random-ticks} 的有效值是拒绝，也不落雪。
     * 只把 {@code random-ticks} 设为允许，不会在 {@code block-update} 拒绝时重新落雪。</p>
     *
     * @param level 世界
     * @param pos 将要落雪的位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denySnowFall(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.disableSnowFormation) {
            return true;
        }
        if (config.allowedSnowFallOver != null && !config.allowedSnowFallOver.isEmpty()
                && !listed(config.allowedSnowFallOver, level.getBlockState(pos.below()))) {
            return true;
        }
        return SectionUpdateCache.denies(level, pos, Flags.SNOW_FALL);
    }

    /**
     * 判断是否应阻止霜冰化成水。
     *
     * <p>只在 {@code frosted-ice-melt} 为拒绝时返回 {@code true}。未设置和允许都不拦截。
     * 年龄增加不经过这里。普通冰的 {@code ice-melt} 另算。</p>
     *
     * @param level 世界
     * @param pos 霜冰位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyFrostedIceMelt(Level level, BlockPos pos) {
        return deniesFlag(level, pos, null, Flags.FROSTED_ICE_MELT);
    }

    /**
     * 判断是否应阻止水变成霜冰。
     *
     * <p>有效值来自 {@code frosted-ice-form}。区域上没写时跟随 {@code block-update}。
     * 两者都没写成拒绝时不拦截。</p>
     *
     * @param level 世界
     * @param pos 将要变成霜冰的位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyFrostedIceForm(Level level, BlockPos pos) {
        return deniesFlag(level, pos, null, Flags.FROSTED_ICE_FORM);
    }

    /**
     * 判断是否应阻止蘑菇扩散或长成巨型蘑菇。
     *
     * <p>客户端返回 {@code false}。服务端上，{@code dynamics.disable-mushroom-spread} 为 {@code true} 时返回 {@code true}，与区域开关无关。
     * 该配置为 {@code false} 时，只在区域启用且 {@code mushroom-growth} 为拒绝时返回 {@code true}。</p>
     *
     * @param level 世界
     * @param pos 蘑菇或将要长出蘑菇的位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyMushroomGrowth(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return deniesConfiguredGrief(level, pos, config.disableMushroomSpread, Flags.MUSHROOMS);
    }

    /**
     * 判断是否应阻止菌丝的这次随机刻。
     *
     * <p>客户端返回 {@code false}。服务端上，{@code dynamics.disable-mycelium-spread} 为 {@code true} 时返回 {@code true}，与区域开关无关。
     * 该配置为 {@code false} 时，只在区域启用且 {@code mycelium-spread} 为拒绝时返回 {@code true}。
     * 调用方会取消整次随机刻，蔓延和不能存活时退化成泥土都不发生。</p>
     *
     * @param level 世界
     * @param pos 菌丝位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyMyceliumSpread(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return deniesConfiguredGrief(level, pos, config.disableMyceliumSpread, Flags.MYCELIUM_SPREAD);
    }

    /**
     * 判断是否应阻止幽匿蔓延。
     *
     * <p>客户端返回 {@code false}。服务端上，{@code dynamics.disable-sculk-growth} 为 {@code true} 时返回 {@code true}，与区域开关无关。
     * 该配置为 {@code false} 时，只在区域启用且 {@code sculk-growth} 为拒绝时返回 {@code true}。
     * 世界生成中的游标由调用方在调用本方法之前返回，不会进入这里。</p>
     *
     * @param level 世界
     * @param pos 游标所在位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denySculkGrowth(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return deniesConfiguredGrief(level, pos, config.disableSculkGrowth, Flags.SCULK_GROWTH);
    }

    /**
     * 判断是否应阻止耕地在随机刻里干成泥土。
     *
     * <p>客户端返回 {@code false}。服务端上，{@code dynamics.disable-soil-dehydration} 为 {@code true} 时返回 {@code true}，与区域开关无关。
     * 该配置为 {@code false} 时，只在区域启用且 {@code soil-dry} 为拒绝时返回 {@code true}。
     * 玩家和其他生物踩踏不经过这里。</p>
     *
     * @param level 世界
     * @param pos 耕地位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denySoilDry(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return deniesConfiguredGrief(level, pos, config.disableSoilDehydration, Flags.SOIL_DRY);
    }

    /**
     * 判断是否应阻止耕地湿度变化。
     *
     * <p>客户端返回 {@code false}。服务端上，{@code dynamics.disable-soil-moisture-change} 为 {@code true} 时返回 {@code true}，与区域开关无关。
     * 该配置为 {@code false} 时，只在区域启用且 {@code moisture-change} 为拒绝时返回 {@code true}。
     * 湿度增加和减少都算。干成泥土不经过这里。</p>
     *
     * @param level 世界
     * @param pos 耕地位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyMoistureChange(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return deniesConfiguredGrief(level, pos, config.disableSoilMoistureChange, Flags.MOISTURE_CHANGE);
    }

    /**
     * 判断是否应阻止珊瑚缺水后变成死亡珊瑚。
     *
     * <p>客户端返回 {@code false}。服务端上，{@code dynamics.disable-coral-block-fade} 为 {@code true} 时返回 {@code true}，与区域开关无关。
     * 该配置为 {@code false} 时，只在区域启用且 {@code coral-fade} 为拒绝时返回 {@code true}。</p>
     *
     * @param level 世界
     * @param pos 珊瑚位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyCoralFade(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return deniesConfiguredGrief(level, pos, config.disableCoralBlockFade, Flags.CORAL_FADE);
    }

    /**
     * 判断是否应阻止铜块随时间氧化。
     *
     * <p>客户端返回 {@code false}。服务端上，{@code dynamics.disable-copper-block-fade} 为 {@code true} 时返回 {@code true}，与区域开关无关。
     * 该配置为 {@code false} 时，只在区域启用且 {@code copper-fade} 为拒绝时返回 {@code true}。
     * 雷击清理铜锈不经过这里。</p>
     *
     * @param level 世界
     * @param pos 铜块位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyCopperFade(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return deniesConfiguredGrief(level, pos, config.disableCopperBlockFade, Flags.COPPER_FADE);
    }

    /**
     * 判断是否应阻止岩浆遇水变成石头、黑曜石或圆石。
     *
     * <p>客户端返回 {@code false}。服务端上，{@code dynamics.disable-lava-harden} 为 {@code true} 时返回 {@code true}，与区域开关无关。
     * 该配置为 {@code false} 时，只在区域启用且 {@code lava-harden} 为拒绝时返回 {@code true}。
     * 蓝冰与灵魂土把岩浆变成玄武岩不经过这里。</p>
     *
     * @param level 世界
     * @param pos 将要硬化的位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyLavaHarden(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return deniesConfiguredGrief(level, pos, config.disableLavaHarden, Flags.LAVA_HARDEN);
    }

    /**
     * 判断岩浆是否不能流到这个位置。
     *
     * <p>{@code fire.lava-spread-blocks} 为空时不限制。非空时，只有目标下方的方块在名单里才允许蔓延。
     * 遇水硬化不经过这里。</p>
     *
     * @param level 世界
     * @param pos 岩浆将要流到的位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyLavaSpread(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null || config.allowedLavaSpreadOver == null || config.allowedLavaSpreadOver.isEmpty()) {
            return false;
        }
        return !listed(config.allowedLavaSpreadOver, level.getBlockState(pos.below()));
    }

    /**
     * 判断这次雷击是否应整体取消。
     *
     * <p>{@code lightning} 为拒绝，或落点、落点下方的方块在
     * {@code weather.prevent-lightning-strike-blocks} 里时返回 {@code true}。
     * 取消后不引火、不命中生物、不给避雷针充能，也不清理铜锈。
     * 未设置该标志时不因标志拦截。</p>
     *
     * @param level 世界
     * @param pos 闪电所在方块
     * @return 需要取消这次雷击时返回 {@code true}
     */
    public static boolean denyLightningStrike(Level level, BlockPos pos) {
        if (deniesFlag(level, pos, null, Flags.LIGHTNING)) {
            return true;
        }
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return listed(config.disallowedLightningBlocks, level.getBlockState(pos))
                || listed(config.disallowedLightningBlocks, level.getBlockState(pos.below()));
    }

    /**
     * 判断雷击是否不应在该位置引火。
     *
     * <p>{@code weather.disable-lightning-strike-fire} 为 {@code true} 时不引火，生物仍会被命中。
     * {@code lightning} 为拒绝或落点在阻止名单里时，引火同样不发生。</p>
     *
     * @param level 世界
     * @param pos 闪电所在方块
     * @return 需要阻止引火时返回 {@code true}
     */
    public static boolean denyLightningFire(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config != null && config.preventLightningFire) {
            return true;
        }
        return denyLightningStrike(level, pos);
    }

    /**
     * 判断猪是否不应被雷劈成僵尸猪灵。
     *
     * <p>只看 {@code weather.disable-pig-zombification}。为 {@code true} 时不转化，雷击伤害仍在。
     * 与区域开关无关。</p>
     *
     * @param level 世界
     * @return 需要阻止转化时返回 {@code true}
     */
    public static boolean denyPigZap(Level level) {
        WorldConfiguration config = config(level);
        return config != null && config.disablePigZap;
    }

    /**
     * 判断村民是否不应被雷劈成女巫。
     *
     * <p>只看 {@code weather.disable-villager-witchification}。为 {@code true} 时不转化，雷击伤害仍在。
     * 与区域开关无关。</p>
     *
     * @param level 世界
     * @return 需要阻止转化时返回 {@code true}
     */
    public static boolean denyVillagerZap(Level level) {
        WorldConfiguration config = config(level);
        return config != null && config.disableVillagerZap;
    }

    /**
     * 判断苦力怕是否不应被雷劈成高压苦力怕。
     *
     * <p>只看 {@code weather.disable-powered-creepers}。为 {@code true} 时不充电，雷击伤害仍在。
     * 与区域开关无关。</p>
     *
     * @param level 世界
     * @return 需要阻止充电时返回 {@code true}
     */
    public static boolean denyCreeperPower(Level level) {
        WorldConfiguration config = config(level);
        return config != null && config.disableCreeperPower;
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
        return SectionUpdateCache.denies(level, pos, Flags.LEAF_DECAY);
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
        return SectionUpdateCache.denies(level, pos, Flags.GRASS_SPREAD);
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
        return SectionUpdateCache.denies(level, pos, Flags.ICE_MELT);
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
        return SectionUpdateCache.denies(level, pos, Flags.SNOW_MELT);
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
        return SectionUpdateCache.denies(level, pos, Flags.CROP_GROWTH);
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
        return SectionUpdateCache.denies(level, pos, Flags.VINE_GROWTH);
    }

    /**
     * 判断是否应阻止该位置的紫水晶生长。
     *
     * <p>先看 {@code dynamics.disable-rock-growth}。该配置为 {@code false} 时看 {@code rock-growth} 的有效值，区域上没写时跟随 {@code random-ticks}。</p>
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
        return SectionUpdateCache.denies(level, pos, Flags.ROCK_GROWTH);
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
     * 判断是否应阻止在该位置生成经验球。
     *
     * <p>{@code protection.disable-xp-orb-drops} 为 true 时不生成。区域启用时，
     * {@code exp-drops} 为拒绝也不生成。未设置不算拒绝。已经存在的经验球不受影响。</p>
     *
     * @param level 世界
     * @param pos 生成位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyExpSpawn(ServerLevel level, BlockPos pos) {
        return denyExpSpawn(location(level, pos));
    }

    /**
     * 判断是否应阻止在该位置生成经验球。
     *
     * @param location 生成位置
     * @return 需要阻止时返回 {@code true}
     */
    public static boolean denyExpSpawn(com.sk89q.worldedit.util.Location location) {
        if (!(location.getExtent() instanceof com.sk89q.worldedit.world.World world)) {
            return false;
        }
        WorldConfiguration config = config(world);
        if (config == null) {
            return false;
        }
        if (config.disableExpDrops) {
            return true;
        }
        if (!config.useRegions) {
            return false;
        }
        RegionQuery query = query();
        if (query == null) {
            return false;
        }
        try {
            return query.queryState(location, (RegionAssociable) null, Flags.EXP_DROPS) == StateFlag.State.DENY;
        } catch (RuntimeException e) {
            return false;
        }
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
     * 判断玩家使用船或矿车物品时是否应取消这次生成。
     *
     * <p>只在 {@code vehicle-place} 为拒绝时取消，这时物品不会被消耗。
     * 未设置不取消，放置会继续，物品由原版消耗。</p>
     *
     * @param level 世界
     * @param player 使用者
     * @param pos 载具将要出现的位置
     * @return 需要取消时返回 {@code true}
     */
    public static boolean denyVehiclePlace(Level level, @Nullable Player player, BlockPos pos) {
        return deniesFlag(level, pos, player, Flags.PLACE_VEHICLE);
    }

    /**
     * 判断这次开始骑乘是否应取消。
     *
     * <p>玩家只看 {@code ride}，未设置不取消。非玩家进入船或矿车时，
     * {@code mobs.block-vehicle-entry} 为 true 则取消，与区域开关无关。
     * 玩家不受该配置影响。</p>
     *
     * @param passenger 即将骑上的实体
     * @param vehicle 被骑的实体
     * @return 需要取消时返回 {@code true}
     */
    public static boolean denyStartRiding(Entity passenger, Entity vehicle) {
        if (passenger.level().isClientSide()) {
            return false;
        }
        if (passenger instanceof ServerPlayer player) {
            return deniesFlag(player.level(), vehicle.blockPosition(), player, Flags.RIDE);
        }
        WorldConfiguration config = config(passenger.level());
        return config != null
                && config.blockEntityVehicleEntry
                && (vehicle instanceof AbstractBoat || vehicle instanceof AbstractMinecart);
    }

    /**
     * 判断玩家跳上耕地时是否应保持耕地，避免上面的作物被挤掉。
     *
     * <p>玩家在 {@code crops.disable-player-trampling} 为 true，或区域启用且
     * {@code block-trampling} 为拒绝时取消。其他生物只看
     * {@code crops.disable-creature-trampling}。没有来源实体时不取消。
     * 缺水，以及上方方块让耕地无法存留，都会以空来源把耕地变成泥土。</p>
     *
     * @param entity 踩踏者；没有实体来源时为 {@code null}
     * @param level 世界
     * @param pos 耕地位置
     * @return 需要取消这次踩踏时返回 {@code true}
     */
    public static boolean denyCropTrample(@Nullable Entity entity, Level level, BlockPos pos) {
        return denyTrample(entity, level, pos);
    }

    /**
     * 判断是否应取消海龟蛋被踩碎。
     *
     * <p>玩家看 {@code turtle-egg.disable-player-trampling}，其他生物看
     * {@code turtle-egg.disable-creature-trampling}。没有来源实体时不取消。</p>
     *
     * @param entity 踩踏者
     * @param level 世界
     * @param pos 蛋的位置
     * @return 需要取消时返回 {@code true}
     */
    public static boolean denyTurtleEggTrample(@Nullable Entity entity, Level level, BlockPos pos) {
        return denyEggTrample(entity, level, pos, false);
    }

    /**
     * 判断是否应取消嗅探兽蛋被踩碎。
     *
     * <p>玩家看 {@code sniffer-egg.disable-player-trampling}，其他生物看
     * {@code sniffer-egg.disable-creature-trampling}。26.2 的嗅探兽蛋方块
     * 本身不会因踩踏破碎，因此打开配置后踩上去仍然不会碎。</p>
     *
     * @param entity 踩踏者
     * @param level 世界
     * @param pos 蛋的位置
     * @return 配置要求阻止该踩踏者时返回 {@code true}
     */
    public static boolean denySnifferEggTrample(@Nullable Entity entity, Level level, BlockPos pos) {
        return denyEggTrample(entity, level, pos, true);
    }

    /**
     * 判断踩上垂滴叶并开始倾斜是否应取消。
     *
     * <p>骨粉催生不调用本方法。只在 {@code use-dripleaf} 为拒绝时取消。未设置不取消。</p>
     *
     * @param level 世界
     * @param player 关联玩家；踩踏没有玩家时为 {@code null}
     * @param pos 垂滴叶位置
     * @return 需要取消时返回 {@code true}
     */
    public static boolean denyDripleaf(Level level, @Nullable Player player, BlockPos pos) {
        return deniesFlag(level, pos, player, Flags.USE_DRIPLEAF);
    }

    /**
     * 判断末影龙是否应留下这个方块。
     *
     * <p>{@code mobs.block-enderdragon-block-damage} 为 true 时，整个世界都不拆。
     * 否则只在区域启用且 {@code enderdragon-block-damage} 为拒绝时留下。
     * 未设置不拦截。生物破坏规则关闭时，原版本身就不会拆。</p>
     *
     * @param level 世界
     * @param pos 将要被拆掉的方块
     * @return 需要留下方块时返回 {@code true}
     */
    public static boolean denyDragonBlockDamage(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return deniesConfiguredGrief(level, pos, config.blockEnderDragonBlockDamage, Flags.ENDERDRAGON_BLOCK_DAMAGE);
    }

    /**
     * 判断末影龙死亡时是否应跳过退出传送门。
     *
     * <p>只看 {@code mobs.block-enderdragon-portal-creation}。调用方只在龙死亡放置传送门时使用。
     * 重生、中止重生和缺门补放不经过这里。龙蛋和折跃门也不经过这里。</p>
     *
     * @param level 末地
     * @return 需要跳过传送门时返回 {@code true}
     */
    public static boolean denyDragonPortal(ServerLevel level) {
        WorldConfiguration config = config(level);
        return config != null && config.blockEnderDragonPortalCreation;
    }

    /**
     * 判断末影人是否应停止这次拿起或放下。
     *
     * <p>{@code mobs.disable-enderman-griefing} 为 true 时，整个世界都不搬。
     * 否则只在区域启用且 {@code enderman-grief} 为拒绝时停止。未设置不拦截。
     * 拿起被拒绝时方块留在原地，末影人也不进入携带状态。
     * 放下被拒绝时不写入方块，末影人继续携带原来的方块。</p>
     *
     * @param level 世界
     * @param pos 拿起或放下的位置
     * @return 需要停止这次搬动时返回 {@code true}
     */
    public static boolean denyEndermanGrief(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return deniesConfiguredGrief(level, pos, config.disableEndermanGriefing, Flags.ENDER_BUILD);
    }

    /**
     * 判断雪傀儡是否应跳过这一格雪。
     *
     * <p>{@code mobs.disable-snowman-trails} 为 true 时，整个世界都不放雪。
     * 否则只在区域启用且 {@code snowman-trails} 为拒绝时跳过。未设置不拦截。
     * 生物破坏规则关闭时，原版本身就不会放雪。</p>
     *
     * @param level 世界
     * @param pos 将要放雪的位置
     * @return 需要跳过时返回 {@code true}
     */
    public static boolean denySnowmanTrail(Level level, BlockPos pos) {
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        return deniesConfiguredGrief(level, pos, config.disableSnowmanTrails, Flags.SNOWMAN_TRAILS);
    }

    /**
     * 判断劫掠兽是否应留下树叶或作物。
     *
     * <p>只在区域启用且 {@code ravager-grief} 为拒绝时留下。未设置不拦截。
     * 没有对应的世界配置。生物破坏规则关闭时，原版本身就不会破坏。</p>
     *
     * @param level 世界
     * @param pos 树叶或作物的位置
     * @return 需要留下时返回 {@code true}
     */
    public static boolean denyRavagerGrief(Level level, BlockPos pos) {
        return deniesFlag(level, pos, null, Flags.RAVAGER_RAVAGE);
    }

    /**
     * 判断僵尸是否应留下这扇门。
     *
     * <p>只看 {@code mobs.block-zombie-door-destruction}。卫道士等其他拆门生物不经过这里。</p>
     *
     * @param level 世界
     * @return 需要留下门时返回 {@code true}
     */
    public static boolean denyZombieDoor(Level level) {
        WorldConfiguration config = config(level);
        return config != null && config.blockZombieDoorDestruction;
    }

    /**
     * 判断右键方块是否因交互白名单而直接放行。
     *
     * @param level 世界
     * @param blockId 方块标识，形如 {@code minecraft:chest}
     * @return 命中白名单时返回 {@code true}
     */
    public static boolean allowsInteraction(Level level, @Nullable String blockId) {
        WorldConfiguration config = config(level);
        return config != null && blockId != null && config.interactionWhitelist.contains(blockId);
    }

    /**
     * 判断手持物品右键时是否要在脚下方块再发一次方块使用。
     *
     * @param level 世界
     * @param stack 正在使用的那只手的物品
     * @return 物品标识在 {@code event-handling.emit-block-use-at-feet} 中时返回 {@code true}
     */
    public static boolean emitsBlockUseAtFeet(Level level, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        WorldConfiguration config = config(level);
        if (config == null || config.useAtFeetItems.isEmpty()) {
            return false;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && config.useAtFeetItems.contains(id.toString());
    }

    /**
     * 判断末影珍珠落地后是否应取消传送。
     *
     * <p>投掷者或落点任一位置的 {@code enderpearl} 为拒绝时取消。默认允许。
     * 没有玩家投掷者时不取消。</p>
     *
     * @param owner 珍珠的主人
     * @param landing 落点
     * @return 需要取消传送时返回 {@code true}
     */
    public static boolean denyEnderPearl(@Nullable Entity owner, BlockPos landing) {
        if (!(owner instanceof ServerPlayer player)) {
            return false;
        }
        return deniesFlag(player.level(), player.blockPosition(), player, Flags.ENDERPEARL)
                || deniesFlag(player.level(), landing, player, Flags.ENDERPEARL);
    }

    /**
     * 判断紫颂果是否应取消随机传送。
     *
     * <p>只处理紫颂果。{@code chorus-fruit-teleport} 默认允许，只有拒绝才取消传送。
     * 果实本身是否被吃掉由原版决定。</p>
     *
     * @param user 食用者
     * @param stack 被食用的物品
     * @return 需要取消传送时返回 {@code true}
     */
    public static boolean denyChorusTeleport(LivingEntity user, ItemStack stack) {
        if (!stack.is(Items.CHORUS_FRUIT)) {
            return false;
        }
        Player player = user instanceof Player value ? value : null;
        return deniesFlag(user.level(), user.blockPosition(), player, Flags.CHORUS_TELEPORT);
    }

    /**
     * 判断喷溅药水或滞留药水云是否应在该位置停止施加效果。
     *
     * <p>只在 {@code potion-splash} 为拒绝时停止。未设置不停止。饮水和其他来源不看这个标志。</p>
     *
     * @param source 效果来源，喷溅药水或区域效果云
     * @return 需要停止施加时返回 {@code true}
     */
    public static boolean denyPotionSplash(@Nullable Entity source) {
        if (!(source instanceof AbstractThrownPotion) && !(source instanceof AreaEffectCloud)) {
            return false;
        }
        return deniesFlag(source.level(), source.blockPosition(), null, Flags.POTION_SPLASH);
    }

    /**
     * 判断这个效果是否在名单内，不能施加到该生物身上。
     *
     * <p>名单来自 {@code gameplay.block-potions}。生物所在位置没有任何玩家区域时仍可施加。
     * 玩家拥有 {@code worldguard.override.potions} 时可以施加，但喷溅或滞留来源在
     * {@code gameplay.block-potions-overly-reliably} 为 true 时不能靠该权限绕过。
     * {@code gameplay.disable-conduit-effects} 为 true 时，潮涌能量不施加，与区域和名单无关。</p>
     *
     * @param entity 将要获得效果的生物
     * @param effect 将要施加的效果
     * @param splashOrigin 来源是喷溅药水或滞留药水云时为 {@code true}
     * @return 需要取消施加时返回 {@code true}
     */
    public static boolean denyBlockedPotion(LivingEntity entity, MobEffectInstance effect, boolean splashOrigin) {
        if (entity.level().isClientSide()) {
            return false;
        }
        WorldConfiguration config = config(entity.level());
        if (config == null) {
            return false;
        }
        if (config.disableConduitEffects && effect.is(MobEffects.CONDUIT_POWER)) {
            return true;
        }
        if (config.blockedPotions.isEmpty() || !config.useRegions || !inUserRegion(entity.level(), entity.blockPosition())) {
            return false;
        }
        Identifier id = BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect().value());
        if (id == null || !config.blockedPotions.contains(id.toString())) {
            return false;
        }
        if (!splashOrigin || !config.blockPotionsAlways) {
            if (entity instanceof ServerPlayer player && FabricPlayer.wrap(player).hasPermission("worldguard.override.potions")) {
                return false;
            }
        }
        return true;
    }

    /**
     * 判断是否应阻止实体改动方块，对应上游的 {@code EntityChangeBlockEvent}。
     *
     * <p>26.2 没有对应的独立事件，这里挂在 {@code Entity#mayInteract} 上。
     * 弹射物只有主人是玩家时才转给该玩家的 {@code mayInteract}，因此才会进入这里。
     * 没有主人时原版直接允许互动；主人存在且不是玩家时才看生物破坏规则。
     * 这两种都不经过本方法。
     * 非玩家按非成员计算。{@code build} 与 {@code block-place} 的 {@code testBuild}
     * 未通过才阻止。末影人搬方块、凋灵破坏方块等专用逻辑不经过它。</p>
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
     * 判断饱食度带来的自然回血是否应取消。
     *
     * <p>{@code default.disable-health-regain} 为 {@code true} 时，该世界内不回血，
     * 与区域开关和绕过都无关。否则只在区域启用、玩家没有绕过、且
     * {@code natural-health-regen} 为拒绝时取消。未设置和允许都不取消。</p>
     *
     * @param player 正在结算饥饿的玩家
     * @return 需要取消这次治疗时返回 {@code true}
     */
    public static boolean denyHealthRegen(ServerPlayer player) {
        Level level = player.level();
        if (level.isClientSide()) {
            return false;
        }
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (config.disableHealthRegain) {
            return true;
        }
        if (!config.useRegions) {
            return false;
        }
        try {
            LocalPlayer localPlayer = FabricPlayer.wrap(player);
            if (WorldGuard.getInstance().getPlatform().getSessionManager()
                    .hasBypass(localPlayer, localPlayer.getWorld())) {
                return false;
            }
            return deniesFlag(level, player.blockPosition(), player, Flags.HEALTH_REGEN);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 戴着雕刻南瓜的玩家在水下是否应保持呼吸。
     *
     * <p>只在 {@code default.pumpkin-scuba} 为 {@code true} 时成立。头盔必须是雕刻南瓜。
     * 配置为 {@code false} 或平台未就绪时返回 {@code false}，溺水仍按原版计算。</p>
     *
     * @param player 玩家
     * @return 应视为可以在水下呼吸时返回 {@code true}
     */
    public static boolean pumpkinScuba(ServerPlayer player) {
        WorldConfiguration config = config(player.level());
        if (config == null || !config.pumpkinScuba) {
            return false;
        }
        return player.getItemBySlot(EquipmentSlot.HEAD).is(Items.CARVED_PUMPKIN);
    }

    /**
     * 玩家是否因 {@code auto-no-drowning-group} 而在水下呼吸。
     *
     * <p>进服时若全局键为 {@code true} 且玩家属于 {@code wg-amphibious} 组，会话会记下水下呼吸。
     * 这里只读那份记录。会话尚未建立、平台未就绪或没有打开该模式时返回 {@code false}，
     * 溺水仍按原版计算。</p>
     *
     * @param player 玩家
     * @return 应视为可以在水下呼吸时返回 {@code true}
     */
    public static boolean amphibious(ServerPlayer player) {
        try {
            if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
                return false;
            }
            FabricSessionManager sessions = platform.getFabricSessionManager();
            if (sessions == null) {
                return false;
            }
            Session session = sessions.getIfPresent(FabricPlayer.wrap(player));
            if (session == null) {
                return false;
            }
            WaterBreathing breathing = session.getHandler(WaterBreathing.class);
            return breathing != null && breathing.hasWaterBreathing();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 判断这次漏斗搬运是否应取消。
     *
     * <p>{@code event-handling.ignore-hopper-item-move-events} 为 {@code true}，
     * 区域未启用，或漏斗被红石关掉时，不取消。冷却中的漏斗由调用方跳过。
     * 漏斗输出方向上的位置，或正上方的位置，{@code chest-access} 或 {@code build}
     * 为拒绝时取消。目标位置以漏斗所在位置为来源区域，按非玩家区域重叠关联判定：
     * 目标区域与漏斗所在区域相同或为其子区域时按所有者判定；
     * 来源为空且目标为全局区域，或目标区域及其祖先区域的有效
     * {@code nonplayer-protection-domains} 与来源区域有交集时同样按所有者判定；
     * 其余情况按非成员判定。{@code protection.use-max-priority-association}
     * 开启时只考虑最高优先级的来源区域。搬运被拒绝时，若
     * {@code event-handling.break-hoppers-on-denied-move} 为 {@code true}，
     * 会拆掉漏斗并掉落它和里面的物品。未设置和允许都不取消。
     * 漏斗是空的时不看输出方向；漏斗已满时不看上方。</p>
     *
     * @param level 世界
     * @param pos 漏斗位置
     * @param state 漏斗方块状态
     * @param hopper 漏斗容器
     * @return 需要取消这次搬运时返回 {@code true}
     */
    public static boolean denyHopperMove(Level level, BlockPos pos, BlockState state, Container hopper) {
        if (level.isClientSide() || hopper == null || !state.hasProperty(HopperBlock.FACING)) {
            return false;
        }
        WorldConfiguration config = config(level);
        if (config == null || config.ignoreHopperMoveEvents || !config.useRegions) {
            return false;
        }
        if (!state.getValue(HopperBlock.ENABLED)) {
            return false;
        }
        boolean empty = true;
        boolean full = true;
        for (int slot = 0; slot < hopper.getContainerSize(); slot++) {
            ItemStack stack = hopper.getItem(slot);
            if (!stack.isEmpty()) {
                empty = false;
            }
            if (stack.isEmpty() || stack.getCount() < stack.getMaxStackSize()) {
                full = false;
            }
        }
        boolean denied = (!empty && deniesHopperSpot(level, pos,
                pos.relative(state.getValue(HopperBlock.FACING)), config.useMaxPriorityAssociation))
                || (!full && deniesHopperSpot(level, pos, pos.above(), config.useMaxPriorityAssociation));
        if (!denied) {
            return false;
        }
        if (config.breakDeniedHoppers && level instanceof ServerLevel serverLevel) {
            serverLevel.destroyBlock(pos, true);
        }
        return true;
    }

    /**
     * 该世界是否应停止消耗物品耐久。
     *
     * <p>{@code protection.item-durability} 为 {@code false} 时返回 {@code true}。
     * 默认 {@code true} 时返回 {@code false}，耐久仍按原版扣除。与区域开关无关。
     * 本方法不区分游戏模式。配置为 {@code true} 时不取消，创造模式的无限材料随后由原版跳过。</p>
     *
     * @param level 世界
     * @return 需要跳过耐久扣除时返回 {@code true}
     */
    public static boolean keepItemDurability(Level level) {
        if (level == null || level.isClientSide()) {
            return false;
        }
        WorldConfiguration config = config(level);
        return config != null && !config.itemDurability;
    }

    /**
     * 清掉玩家背包和末影箱里的无限堆叠。
     *
     * <p>只在 {@code protection.remove-infinite-stacks} 为 {@code true} 时检查。
     * 数量大于该物品最大堆叠时换成空物品。数量小于等于 0 时原版已经视为空物品，这里不会再改。
     * 普通堆叠不动。容器槽位由槽位写入时另行清除。</p>
     *
     * @param player 玩家
     */
    public static void clearInfiniteStacks(ServerPlayer player) {
        WorldConfiguration config = config(player.level());
        if (config == null || !config.removeInfiniteStacks) {
            return;
        }
        clearInfinite(player.getInventory());
        clearInfinite(player.getEnderChestInventory());
    }

    /**
     * 这次写入的物品是否应被视为无限堆叠并清掉。
     *
     * @param level 容器所在世界
     * @param stack 将要写入的物品
     * @return 配置开启且该堆叠无限时返回 {@code true}
     */
    public static boolean stripInfiniteStack(Level level, ItemStack stack) {
        if (level == null || level.isClientSide()) {
            return false;
        }
        WorldConfiguration config = config(level);
        return config != null && config.removeInfiniteStacks && isInfinite(stack);
    }

    /**
     * 下落方块是否应留在原地、不生成新的下落实体。
     *
     * <p>暂停期间，沙砾、沙子和红沙都不下落，并向该世界里的玩家显示边界粒子。
     * 暂停关掉后，{@code physics.no-physics-gravel} 只作用于沙砾，
     * {@code physics.no-physics-sand} 作用于沙子和红沙。这两项先于区域开关。
     * 全部下落方块再看 {@code block-gravity} 的有效值。已经生成的下落实体不经过这里。</p>
     *
     * @param level 世界
     * @param pos 方块坐标。暂停时用来显示边界粒子
     * @param state 方块状态，用来区分沙砾、沙子和红沙
     * @return 需要取消下落时返回 {@code true}
     */
    public static boolean denyFalling(Level level, BlockPos pos, BlockState state) {
        if (level == null || level.isClientSide() || state == null) {
            return false;
        }
        boolean gravel = state.is(Blocks.GRAVEL);
        boolean sand = state.is(Blocks.SAND) || state.is(Blocks.RED_SAND);
        if (gravel || sand) {
            if (activityHalted()) {
                showHalt(level, pos);
                return true;
            }
            WorldConfiguration config = config(level);
            if (config != null && (gravel ? config.noPhysicsGravel : config.noPhysicsSand)) {
                return true;
            }
        }
        return SectionUpdateCache.denies(level, pos, Flags.BLOCK_GRAVITY);
    }

    /**
     * 是否禁止把梯子放在另一架梯子上方。
     *
     * <p>只在 {@code physics.vine-like-rope-ladders} 为 {@code true}，
     * 且要放的是梯子、正下方已经是梯子时返回 {@code true}。与区域开关无关。</p>
     *
     * @param level 世界
     * @param pos 梯子将要占据的位置
     * @param block 要放置的方块
     * @return 需要取消这次放置时返回 {@code true}
     */
    public static boolean denyRopeLadder(Level level, BlockPos pos, net.minecraft.world.level.block.Block block) {
        if (level.isClientSide() || block != Blocks.LADDER) {
            return false;
        }
        WorldConfiguration config = config(level);
        return config != null && config.ropeLadders && level.getBlockState(pos.below()).is(Blocks.LADDER);
    }

    /**
     * 水流是否不应冲毁这个方块。
     *
     * <p>{@code physics.disable-water-damage-blocks} 非空，且目标方块在名单里时返回 {@code true}。
     * 空名单不额外保护。空气不保护。岩浆不经过这里。</p>
     *
     * @param level 世界
     * @param state 水流将要替换的方块
     * @return 需要让水流停在这个方块外面时返回 {@code true}
     */
    public static boolean denyWaterDamage(Level level, BlockState state) {
        if (level.isClientSide() || state.isAir()) {
            return false;
        }
        WorldConfiguration config = config(level);
        return config != null && listed(config.preventWaterDamage, state);
    }

    /**
     * 下界传送门是否可以在主世界和下界以外形成。
     *
     * <p>{@code physics.allow-portal-anywhere} 为 {@code true} 时返回 {@code true}，
     * 只要有合格的黑曜石框就可以生成传送门。为 {@code false} 时返回 {@code false}，
     * 仍只允许主世界和下界。</p>
     *
     * @param level 世界
     * @return 应跳过维度限制时返回 {@code true}
     */
    public static boolean allowPortalAnywhere(Level level) {
        if (level.isClientSide()) {
            return false;
        }
        WorldConfiguration config = config(level);
        return config != null && config.allowPortalAnywhere;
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

        // 常雷优先并同时下雨。常雨优先但会把打雷关掉。禁止天气时雨和雷都关掉。
        // 只有未被这些规则指定的降雨保持当前值；打雷不会保持当前值。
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

    /**
     * 暂停是否正在拒绝新的活动。
     *
     * <p>{@code /halt-activity confirm} 置位，{@code -c} 清除。平台未就绪时返回 {@code false}。</p>
     *
     * @return 暂停生效时返回 {@code true}
     */
    public static boolean activityHalted() {
        try {
            if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
                return false;
            }
            return platform.getGlobalStateManager().activityHaltToggle;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 暂停期间是否拒绝这次生物生成。
     *
     * <p>玩家、盔甲架和杂项实体不拒绝。区块加载和维度传送到不了这里。
     * 拒绝时按生成位置向该世界里的玩家显示边界粒子。</p>
     *
     * @param event 生成事件
     * @return 需要取消这次生成时返回 {@code true}
     */
    public static boolean denyHaltedSpawn(com.sk89q.worldguard.fabric.event.entity.SpawnEntityEvent event) {
        if (event == null || !activityHalted() || !com.sk89q.worldguard.fabric.FabricSpawnPolicy.isCheckedMob(event)) {
            return false;
        }
        Location target = event.getTarget();
        if (target != null && target.getExtent() instanceof com.sk89q.worldedit.world.World world) {
            ServerLevel level = FabricWorldGuardPlatform.toNativeWorld(world);
            if (level != null) {
                showHalt(level, BlockPos.containing(target.getX(), target.getY(), target.getZ()));
            }
        }
        return true;
    }

    /**
     * 暂停拒绝时，向该世界里的每名玩家显示边界粒子。
     *
     * <p>粒子是否出现仍由 {@code use-particle-effects} 决定。没有玩家或位置无法转换时不生成粒子。</p>
     *
     * @param level 世界
     * @param pos 被拒绝的位置
     */
    public static void showHalt(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel serverLevel) || pos == null) {
            return;
        }
        com.sk89q.worldedit.world.World world = FabricWorlds.of(level);
        if (world == null) {
            return;
        }
        Location location = new Location(world, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        for (ServerPlayer player : serverLevel.players()) {
            com.sk89q.worldguard.fabric.FabricBoundaryEffects.show(player, location);
        }
    }

    private static WorldConfiguration config(Level level) {
        com.sk89q.worldedit.world.World world = FabricWorlds.of(level);
        return world == null ? null : config(world);
    }

    private static WorldConfiguration config(com.sk89q.worldedit.world.World world) {
        try {
            if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
                return null;
            }
            return platform.getConfigurationManager().get(world);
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

    /**
     * 方块标识是否在配置名单里。
     *
     * @param ids 配置里的方块标识，形如 {@code minecraft:stone}。空名单或 {@code null} 不算命中
     * @param state 要核对的方块
     * @return 标识在名单中时返回 {@code true}
     */
    private static boolean listed(Set<String> ids, BlockState state) {
        if (ids == null || ids.isEmpty() || state == null) {
            return false;
        }
        Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id != null && ids.contains(id.toString());
    }

    /**
     * 判断漏斗在目标位置的搬运是否被拒绝。
     *
     * <p>目标位置的 {@code chest-access} 或 {@code build} 为拒绝时返回 {@code true}。
     * 归属以漏斗位置为来源，按非玩家区域重叠关联判定。未设置和允许都返回 {@code false}。
     * 查询失败时返回 {@code false}。</p>
     *
     * @param level 世界
     * @param hopperPos 漏斗位置
     * @param targetPos 漏斗要读取或写入的位置
     * @param useMaxPriorityAssociation 是否只考虑最高优先级的来源区域
     * @return 这次搬运应被拒绝时返回 {@code true}
     */
    private static boolean deniesHopperSpot(Level level, BlockPos hopperPos, BlockPos targetPos,
                                            boolean useMaxPriorityAssociation) {
        RegionQuery query = query();
        if (query == null) {
            return false;
        }
        try {
            RegionAssociable associable = new DelayedRegionOverlapAssociation(
                    query, location(level, hopperPos), useMaxPriorityAssociation);
            Location location = location(level, targetPos);
            if (query.queryState(location, associable, Flags.CHEST_ACCESS) == StateFlag.State.DENY) {
                return true;
            }
            return query.queryState(location, associable, Flags.BUILD) == StateFlag.State.DENY;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 把容器里数量大于最大堆叠的物品换成空物品。数量小于等于 0 的空物品不动。
     *
     * @param container 玩家背包、末影箱或其它容器
     */
    private static void clearInfinite(Container container) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (isInfinite(container.getItem(slot))) {
                container.setItem(slot, ItemStack.EMPTY);
            }
        }
    }

    /**
     * 数量大于最大堆叠时视为无限堆叠。空物品，以及数量小于等于 0 的堆叠，返回 {@code false}。
     *
     * @param stack 物品
     * @return 是无限堆叠时返回 {@code true}
     */
    private static boolean isInfinite(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getCount() > stack.getMaxStackSize();
    }

    /**
     * 客户端返回 {@code false}。服务端上，世界配置要求拒绝，或区域启用且该位置的标志为拒绝时返回 {@code true}。
     *
     * @param level 世界
     * @param pos 行为发生的位置
     * @param worldDenied 对应世界配置为 {@code true}
     * @param flag 同一行为的区域标志
     * @return 需要取消这次行为时返回 {@code true}
     */
    private static boolean deniesConfiguredGrief(Level level, BlockPos pos, boolean worldDenied, StateFlag flag) {
        if (level.isClientSide()) {
            return false;
        }
        if (worldDenied) {
            return true;
        }
        return deniesFlag(level, pos, null, flag);
    }

    /**
     * 判断该位置的标志是否应拒绝。
     *
     * <p>参与方块动态继承的标志按有效值判断。{@code ice-form} 和 {@code snow-fall} 没写时跟随
     * {@code block-update}；这时若 {@code block-update} 不是拒绝而 {@code random-ticks} 是拒绝，结果是拒绝。
     * 其余没写的开关跟随上一层，上一层拒绝时返回 {@code true}。
     * 其它标志在区域启用且该位置明确拒绝时返回 {@code true}，未设置和允许都返回 {@code false}。
     * 客户端返回 {@code false}。</p>
     *
     * @param level 世界
     * @param pos 位置
     * @param player 相关玩家。方块动态标志不使用这个参数
     * @param flag 要查的标志
     * @return 需要拒绝时返回 {@code true}
     */
    private static boolean deniesFlag(Level level, BlockPos pos, @Nullable Player player, StateFlag flag) {
        if (BlockUpdateRules.tracks(flag)) {
            return SectionUpdateCache.denies(level, pos, flag);
        }
        WorldConfiguration config = config(level);
        if (config == null || !config.useRegions || level.isClientSide()) {
            return false;
        }
        RegionQuery query = query();
        if (query == null) {
            return false;
        }
        try {
            RegionAssociable associable = player instanceof ServerPlayer serverPlayer
                    ? FabricPlayer.wrap(serverPlayer)
                    : null;
            return query.queryState(location(level, pos), associable, flag) == StateFlag.State.DENY;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean denyTrample(@Nullable Entity entity, Level level, BlockPos pos) {
        if (entity == null || level.isClientSide()) {
            return false;
        }
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (entity instanceof Player player) {
            if (config.disablePlayerCropTrampling) {
                return true;
            }
            return deniesFlag(level, pos, player, Flags.TRAMPLE_BLOCKS);
        }
        return config.disableCreatureCropTrampling;
    }

    private static boolean denyEggTrample(@Nullable Entity entity, Level level, BlockPos pos, boolean sniffer) {
        if (entity == null || level.isClientSide()) {
            return false;
        }
        WorldConfiguration config = config(level);
        if (config == null) {
            return false;
        }
        if (entity instanceof Player) {
            return sniffer ? config.disablePlayerSnifferEggTrampling : config.disablePlayerTurtleEggTrampling;
        }
        return sniffer ? config.disableCreatureSnifferEggTrampling : config.disableCreatureTurtleEggTrampling;
    }

    /**
     * 位置落在除全局区域以外的区域里时返回 {@code true}。
     */
    private static boolean inUserRegion(Level level, BlockPos pos) {
        RegionQuery query = query();
        if (query == null || !(level instanceof ServerLevel)) {
            return false;
        }
        try {
            ApplicableRegionSet set = query.getApplicableRegions(location(level, pos));
            if (set == null || set.isVirtual()) {
                return false;
            }
            for (ProtectedRegion region : set.getRegions()) {
                if (!"__global__".equals(region.getId())) {
                    return true;
                }
            }
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
