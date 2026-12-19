package com.sk89q.worldguard.fabric;

import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.fabric.event.entity.DamageEntityEvent;
import com.sk89q.worldguard.fabric.util.FabricWorlds;
import com.sk89q.worldguard.protection.association.Associables;
import com.sk89q.worldguard.protection.association.RegionAssociable;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * 按伤害类型、来源实体和世界配置决定是否取消这次伤害。
 *
 * <p>区域 flag 只在该世界启用区域时参与。{@code player-damage.*} 与
 * {@code mobs.anti-wolf-dumbness} 不依赖区域开关。摔落与生物伤害同时看
 * flag 和对应的关闭配置时，任一要求拒绝就拒绝。已驯服的狼在
 * {@code mobs.anti-wolf-dumbness} 为 true 时，除虚空伤害外一律取消。
 * 其它类型在伤害来源缺失时无法区分，不取消。</p>
 *
 * <p>{@code /kill} 与不写 {@code by} 的 {@code /damage} 造成的伤害没有来源实体，
 * 由 {@link #isCommandDamage} 识别。这两类伤害不经过 {@link #deny(DamageEntityEvent)}，
 * 调用方先放行。</p>
 */
public final class FabricDamagePolicy {

    private FabricDamagePolicy() {
    }

    /**
     * 判断这次伤害是否由原版的管理员命令直接造成。
     *
     * <p>{@code /kill} 造成的伤害类型是 {@code generic_kill}，不写 {@code by} 的
     * {@code /damage <目标> <数值>} 是 {@code generic}，两者都不带来源实体。没有来源实体，
     * 这次伤害就归不到任何玩家或生物名下，区域判定只能按非成员处理。原版里
     * {@code generic_kill} 只有 {@code /kill} 在用；{@code generic} 另有蜜蜂蜇人后自毁
     * 这一用法，同样不带来源实体，一并识别。写了伤害类型但没写 {@code by} 的
     * {@code /damage} 与环境伤害无法区分，不在识别范围内。</p>
     *
     * @param event 伤害事件，可以不带伤害来源
     * @return 伤害类型是这两种之一，并且不带任何来源实体时返回 true
     */
    public static boolean isCommandDamage(DamageEntityEvent event) {
        DamageSource source = event.getDamageSource();
        if (source == null || source.getEntity() != null || source.getDirectEntity() != null) {
            return false;
        }
        return source.is(DamageTypes.GENERIC_KILL) || source.is(DamageTypes.GENERIC);
    }

    /**
     * 判断这次伤害是否应取消，并在配置要求时把玩家移出固体方块或虚空。
     *
     * <p>熔岩或火焰被关闭时清除着火。溺水被关闭时把氧气设为最大值。虚空传送
     * 且 {@code player-damage.reset-fall-on-void-teleport} 为 true 时清除摔落距离。
     * 判定抛出异常时返回 false，不取消伤害。</p>
     *
     * @param event 伤害事件，可以不带伤害来源
     * @return 是否取消伤害
     */
    public static boolean deny(DamageEntityEvent event) {
        if (!ready()) {
            return false;
        }
        try {
            Entity target = event.getEntity();
            DamageSource source = event.getDamageSource();
            FabricWorldConfiguration config = config(FabricWorlds.of(target));
            if (config == null) {
                return false;
            }
            if (target instanceof Wolf wolf && wolf.isTame() && config.antiWolfDumbness && !is(source, DamageTypes.FELL_OUT_OF_WORLD)) {
                return true;
            }
            if (!(target instanceof ServerPlayer player)) {
                return deniesCreature(event, config, source, NON_MEMBER);
            }
            if (deniesPlayer(player, event, config, source)) {
                return true;
            }
            return deniesCreature(event, config, source, playerSubject(player));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 按配置移除攻击者。调用方在玩家处于无敌会话时调用，本方法不判断无敌。
     *
     * <p>{@code regions.invincibility-removes-mobs} 为 true 时，弹射物改为移除射手。
     * 其它情况移除攻击者：有直接来源时用直接来源，没有时退回来源实体。玩家和已驯服
     * 生物不移除。配置关闭、攻击者不是生物，或平台尚未就绪时不做任何事。</p>
     *
     * @param victim 受伤的玩家
     * @param source 伤害来源
     */
    public static void discardAttacker(ServerPlayer victim, DamageSource source) {
        if (!ready()) {
            return;
        }
        try {
            FabricWorldConfiguration config = config(FabricWorlds.of(victim));
            if (config == null || !config.regionInvinciblityRemovesMobs) {
                return;
            }
            Entity attacker = attacker(source);
            if (attacker instanceof Projectile projectile && projectile.getOwner() instanceof Entity owner) {
                attacker = owner;
            }
            if (attacker instanceof Player || !(attacker instanceof LivingEntity)) {
                return;
            }
            if (attacker instanceof TamableAnimal tamable && tamable.isTame()) {
                return;
            }
            attacker.discard();
        } catch (RuntimeException ignored) {
            // 移除失败时保留攻击者。调用方仍会拒绝这次伤害。
        }
    }

    /**
     * 判断该世界是否关闭了玩家死亡消息。
     *
     * @param player 死亡的玩家
     * @return 是否不发送死亡消息
     */
    public static boolean suppressDeathMessages(ServerPlayer player) {
        if (!ready()) {
            return false;
        }
        try {
            FabricWorldConfiguration config = config(FabricWorlds.of(player));
            return config != null && config.disableDeathMessages;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 玩家受到的环境伤害、摔落和爆炸伤害。
     *
     * @param player 受伤玩家
     * @param event  伤害事件
     * @param config 世界配置
     * @param source 伤害来源，可能为 {@code null}
     * @return 是否取消
     */
    private static boolean deniesPlayer(ServerPlayer player, DamageEntityEvent event,
                                        FabricWorldConfiguration config, @Nullable DamageSource source) {
        if (is(source, DamageTypes.LIGHTNING_BOLT) && config.disableLightningDamage) {
            return true;
        }
        if (is(source, DamageTypes.LAVA) && config.disableLavaDamage) {
            player.clearFire();
            return true;
        }
        if (isContact(source) && config.disableContactDamage) {
            return true;
        }
        if (is(source, DamageTypes.FELL_OUT_OF_WORLD) && config.teleportOnVoid) {
            moveToOpenSpace(player);
            if (config.safeFallOnVoid) {
                player.resetFallDistance();
            }
            return true;
        }
        if (is(source, DamageTypes.FELL_OUT_OF_WORLD) && config.disableVoidDamage) {
            return true;
        }
        if (is(source, DamageTypes.DROWN) && config.disableDrowningDamage) {
            player.setAirSupply(player.getMaxAirSupply());
            return true;
        }
        if (isFire(source) && config.disableFireDamage) {
            player.clearFire();
            return true;
        }
        if (is(source, DamageTypes.IN_WALL) && config.teleportOnSuffocation) {
            moveToOpenSpace(player);
            return true;
        }
        if (is(source, DamageTypes.IN_WALL) && config.disableSuffocationDamage) {
            return true;
        }
        if (is(source, DamageTypes.FALL)
                && (config.disableFallDamage || flagDenied(event, config, playerSubject(player), Flags.FALL_DAMAGE))) {
            return true;
        }
        return isExplosion(source) && config.disableExplosionDamage;
    }

    /**
     * 对任意受伤实体生效的生物、凋灵、摔落和烟花判定。
     *
     * <p>玩家的摔落与关闭摔落配置已经在 {@link #deniesPlayer} 处理。这里补上
     * 非玩家的摔落 flag，以及生物伤害。{@code player-damage.disable-mob-damage}
     * 只对玩家生效。</p>
     *
     * @param event   伤害事件
     * @param config  世界配置
     * @param source  伤害来源
     * @param subject 区域成员身份
     * @return 是否取消
     */
    private static boolean deniesCreature(DamageEntityEvent event, FabricWorldConfiguration config,
                                          @Nullable DamageSource source, RegionAssociable subject) {
        Entity target = event.getEntity();
        if (!(target instanceof ServerPlayer) && is(source, DamageTypes.FALL)
                && flagDenied(event, config, subject, Flags.FALL_DAMAGE)) {
            return true;
        }
        if (isWither(source) && flagDenied(event, config, subject, Flags.WITHER_DAMAGE)) {
            return true;
        }
        if (isFirework(source) && flagDenied(event, config, subject, Flags.FIREWORK_DAMAGE)) {
            return true;
        }
        if (!nonPlayerMob(source)) {
            return false;
        }
        boolean configDeniesPlayer = target instanceof ServerPlayer && config.disableMobDamage;
        return configDeniesPlayer || flagDenied(event, config, subject, Flags.MOB_DAMAGE);
    }

    /**
     * 区域 flag 是否为拒绝。区域未启用或 flag 未设置时不是拒绝。
     *
     * @param event   伤害事件
     * @param config  世界配置
     * @param subject 区域成员身份
     * @param flag    要查询的 flag
     * @return 是否拒绝
     */
    private static boolean flagDenied(DamageEntityEvent event, FabricWorldConfiguration config,
                                      RegionAssociable subject, StateFlag flag) {
        if (!config.useRegions) {
            return false;
        }
        RegionQuery query = FabricWorldGuardPlatform.instance().getRegionContainer().createQuery();
        return query.queryState(event.getTarget(), subject, flag) == StateFlag.State.DENY;
    }

    /**
     * 非玩家生物造成的伤害。
     *
     * <p>来源实体或其弹射物主人是非玩家生物时返回 true。没有这样的实体时，
     * 伤害类型为 {@code mob_attack}、{@code mob_attack_no_aggro}、
     * {@code mob_projectile} 或 {@code spit} 也返回 true。</p>
     *
     * @param source 伤害来源
     * @return 是否按生物伤害处理
     */
    private static boolean nonPlayerMob(@Nullable DamageSource source) {
        if (source == null) {
            return false;
        }
        if (livingNonPlayer(source.getEntity()) || livingNonPlayer(owner(source.getDirectEntity()))) {
            return true;
        }
        return is(source, DamageTypes.MOB_ATTACK)
                || is(source, DamageTypes.MOB_ATTACK_NO_AGGRO)
                || is(source, DamageTypes.MOB_PROJECTILE)
                || is(source, DamageTypes.SPIT);
    }

    /**
     * 凋灵效果、凋灵本体或凋灵头颅。
     *
     * @param source 伤害来源
     * @return 是否为凋灵效果、凋灵本体或凋灵头颅造成的伤害
     */
    private static boolean isWither(@Nullable DamageSource source) {
        if (source == null) {
            return false;
        }
        if (is(source, DamageTypes.WITHER) || is(source, DamageTypes.WITHER_SKULL)) {
            return true;
        }
        Entity entity = source.getEntity();
        Entity direct = source.getDirectEntity();
        return isWitherEntity(entity) || isWitherEntity(direct);
    }

    /**
     * 实体类型是否为凋灵或凋灵头颅。
     *
     * @param entity 实体
     * @return 是否匹配
     */
    private static boolean isWitherEntity(@Nullable Entity entity) {
        return entity != null && (entity.getType() == net.minecraft.world.entity.EntityTypes.WITHER
                || entity.getType() == net.minecraft.world.entity.EntityTypes.WITHER_SKULL);
    }

    /**
     * 烟花火箭的爆炸伤害。
     *
     * @param source 伤害来源
     * @return 是否为烟花伤害
     */
    private static boolean isFirework(@Nullable DamageSource source) {
        if (source == null) {
            return false;
        }
        if (is(source, DamageTypes.FIREWORKS)) {
            return true;
        }
        Entity direct = source.getDirectEntity();
        return direct != null && direct.getType() == net.minecraft.world.entity.EntityTypes.FIREWORK_ROCKET;
    }

    /**
     * 生物且不是玩家。
     *
     * @param entity 实体
     * @return 是否为非玩家生物
     */
    private static boolean livingNonPlayer(@Nullable Entity entity) {
        return entity instanceof LivingEntity && !(entity instanceof Player);
    }

    /**
     * 弹射物的主人，其它实体返回 {@code null}。
     *
     * @param entity 直接来源
     * @return 主人
     */
    @Nullable
    private static Entity owner(@Nullable Entity entity) {
        if (entity instanceof Projectile projectile) {
            return projectile.getOwner();
        }
        return null;
    }

    /**
     * 爆炸类伤害，供 {@code player-damage.disable-explosion-damage} 使用。
     *
     * @param source 伤害来源
     * @return 是否为爆炸伤害
     */
    private static boolean isExplosion(@Nullable DamageSource source) {
        return is(source, DamageTypes.EXPLOSION)
                || is(source, DamageTypes.PLAYER_EXPLOSION)
                || is(source, DamageTypes.FIREWORKS)
                || is(source, DamageTypes.WITHER_SKULL)
                || is(source, DamageTypes.FIREBALL)
                || is(source, DamageTypes.BAD_RESPAWN_POINT);
    }

    /**
     * 仙人掌、浆果丛和石笋的接触伤害。
     *
     * @param source 伤害来源
     * @return 是否为接触伤害
     */
    private static boolean isContact(@Nullable DamageSource source) {
        return is(source, DamageTypes.CACTUS)
                || is(source, DamageTypes.SWEET_BERRY_BUSH)
                || is(source, DamageTypes.STALAGMITE);
    }

    /**
     * 着火、营火、高温方块和无归属火球造成的火焰伤害。岩浆和雷击另有配置。
     *
     * @param source 伤害来源
     * @return 是否为火焰伤害
     */
    private static boolean isFire(@Nullable DamageSource source) {
        return is(source, DamageTypes.IN_FIRE)
                || is(source, DamageTypes.ON_FIRE)
                || is(source, DamageTypes.CAMPFIRE)
                || is(source, DamageTypes.HOT_FLOOR)
                || is(source, DamageTypes.SULFUR_CUBE_HOT)
                || is(source, DamageTypes.UNATTRIBUTED_FIREBALL);
    }

    /**
     * 伤害类型是否匹配。来源缺失时不匹配。
     *
     * @param source 伤害来源
     * @param type   伤害类型
     * @return 是否匹配
     */
    private static boolean is(@Nullable DamageSource source, ResourceKey<DamageType> type) {
        return source != null && source.is(type);
    }

    /**
     * 把玩家传送到附近第一处可站立的两格高空间，保留朝向。
     *
     * <p>从玩家所在高度向上找。人已经掉到世界最低处以下时，改从最低处向上找。
     * 所在高度高于世界上限减 2 时，改从上限附近向上找。本列没有空间时再向四周
     * 各四格查找。找不到时留在原地。</p>
     *
     * @param player 玩家
     */
    private static void moveToOpenSpace(ServerPlayer player) {
        ServerLevel level = player.level();
        int originX = player.getBlockX();
        int originZ = player.getBlockZ();
        int minY = level.getMinY();
        int maxY = level.getMaxY();
        int start = player.getBlockY();
        if (start < minY) {
            start = minY;
        }
        if (start > maxY - 2) {
            start = Math.max(minY, maxY - 2);
        }
        if (tryColumn(player, level, originX, originZ, start, maxY)) {
            return;
        }
        for (int radius = 1; radius <= 4; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue;
                    }
                    if (tryColumn(player, level, originX + dx, originZ + dz, start, maxY)) {
                        return;
                    }
                }
            }
        }
    }

    /**
     * 在一条竖直列上寻找两格高的无碰撞空间并传送过去。
     *
     * @param player 玩家
     * @param level  世界
     * @param x      方块 X
     * @param z      方块 Z
     * @param start  起始方块 Y
     * @param maxY   世界最高方块 Y，不含
     * @return 是否已经传送
     */
    private static boolean tryColumn(ServerPlayer player, ServerLevel level, int x, int z, int start, int maxY) {
        for (int y = start; y < maxY - 1; y++) {
            if (passable(level, x, y, z) && passable(level, x, y + 1, z)) {
                player.teleportTo(level, x + 0.5, y, z + 0.5, Set.of(), player.getYRot(), player.getXRot(), false);
                return true;
            }
        }
        return false;
    }

    /**
     * 该格没有碰撞箱，玩家可以站在里面。
     *
     * @param level 世界
     * @param x     方块 X
     * @param y     方块 Y
     * @param z     方块 Z
     * @return 是否可穿过
     */
    private static boolean passable(ServerLevel level, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /**
     * 优先取直接来源。没有直接来源时退回来源实体。两者都没有时返回 {@code null}。
     *
     * @param source 伤害来源
     * @return 攻击者
     */
    @Nullable
    private static Entity attacker(DamageSource source) {
        Entity direct = source.getDirectEntity();
        return direct != null ? direct : source.getEntity();
    }

    /**
     * 玩家作为区域成员参与 flag 查询。
     *
     * @param player 玩家
     * @return 区域关联对象
     */
    private static RegionAssociable playerSubject(ServerPlayer player) {
        return FabricPlayer.wrap(player);
    }

    private static final RegionAssociable NON_MEMBER =
            Associables.constant(com.sk89q.worldguard.domains.Association.NON_MEMBER);

    /**
     * 取得世界配置。平台或配置尚未就绪时返回 {@code null}。
     *
     * @param world 世界
     * @return 世界配置
     */
    @Nullable
    private static FabricWorldConfiguration config(@Nullable World world) {
        if (world == null || !(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
            return null;
        }
        FabricConfigurationManager manager = platform.getConfigurationManager();
        return manager == null ? null : manager.get(world);
    }

    /**
     * 平台是否已经是 Fabric 实现。
     *
     * @return 是否可查询
     */
    private static boolean ready() {
        try {
            return WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
