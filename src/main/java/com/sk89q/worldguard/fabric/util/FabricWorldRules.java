package com.sk89q.worldguard.fabric.util;

import com.sk89q.worldedit.util.Location;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.config.WorldConfiguration;
import com.sk89q.worldguard.fabric.FabricPlayer;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.domains.Association;
import com.sk89q.worldguard.protection.association.Associables;
import com.sk89q.worldguard.protection.association.RegionAssociable;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.WeatherData;

import javax.annotation.Nullable;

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
     * 区域启用且该位置的标志为拒绝时返回 {@code true}。未设置和允许都返回 {@code false}。
     */
    private static boolean deniesFlag(Level level, BlockPos pos, @Nullable Player player, StateFlag flag) {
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
