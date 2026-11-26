package com.sk89q.worldguard.fabric;

import com.sk89q.worldedit.util.Location;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.config.ConfigurationManager;
import com.sk89q.worldguard.fabric.event.entity.SpawnEntityEvent;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * 判断一次生物生成是否应被拒绝。
 *
 * <p>自然生成看 {@code mob-spawning}，列出的类型看 {@code deny-spawn}。
 * 这两个区域标志只在对应的全局事件开关打开、并且世界启用了区域时生效。
 * 生成前开关关闭时，这次生成前检查直接放行。生成前和加入世界都会看来源
 * 是否可追踪，以及 Y 不低于 60 的自然史莱姆。已驯服、指令、刷怪蛋和发射器
 * 只在加入世界时判断。生成前没有实体对象，因此不判断驯服。</p>
 */
public final class FabricSpawnPolicy {

    private FabricSpawnPolicy() {
    }

    /**
     * 这次生成事件是否应取消。
     *
     * <p>区块加载和维度传送不是新的生成，不拒绝。非生物实体不在这里判断。</p>
     *
     * @param event 生成事件
     * @return 应取消时返回 {@code true}
     */
    public static boolean denies(SpawnEntityEvent event) {
        try {
            if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
                return false;
            }
            ConfigurationManager global = platform.getConfigurationManager();
            FabricWorldConfiguration worldConfig = platform.getConfigurationManager().get(event.getWorld());
            if (worldConfig == null) {
                return false;
            }
            if (event.isPreSpawn()) {
                if (!global.useRegionsPreCreatureSpawnEvent) {
                    return false;
                }
                return deniesMob(platform, global, worldConfig, event, true);
            }
            if (!isCheckedMob(event)) {
                return false;
            }
            EntitySpawnReason reason = event.getSpawnReason();
            if (reason == EntitySpawnReason.LOAD || reason == EntitySpawnReason.DIMENSION_TRAVEL) {
                return false;
            }
            return deniesMob(platform, global, worldConfig, event, false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 事件描述的类型是否属于要检查的生物。
     *
     * <p>玩家和盔甲架不算。杂项实体（掉落物、经验球、画、载具）不算。</p>
     *
     * @param event 生成事件
     * @return 需要按生物生成规则检查时返回 {@code true}
     */
    public static boolean isCheckedMob(SpawnEntityEvent event) {
        net.minecraft.world.entity.EntityType<?> nativeType = nativeType(event);
        if (nativeType == null || nativeType == EntityTypes.PLAYER || nativeType == EntityTypes.ARMOR_STAND) {
            return false;
        }
        if (nativeType.getCategory() == MobCategory.MISC) {
            return false;
        }
        Entity entity = event.getEntity();
        return entity == null || (entity instanceof LivingEntity && !(entity instanceof Player));
    }

    private static boolean deniesMob(FabricWorldGuardPlatform platform, ConfigurationManager global,
                                     FabricWorldConfiguration worldConfig, SpawnEntityEvent event, boolean pre) {
        Entity entity = event.getEntity();
        if (!pre && worldConfig.allowTamedSpawns && entity instanceof TamableAnimal tamable && tamable.isTame()) {
            return false;
        }
        if (worldConfig.strictEntitySpawn && !event.getCause().isKnown()) {
            return true;
        }
        EntitySpawnReason reason = event.getSpawnReason();
        if (!pre && worldConfig.blockPluginSpawning && isPluginReason(reason)) {
            return true;
        }
        boolean natural = pre || reason == EntitySpawnReason.NATURAL || reason == EntitySpawnReason.CHUNK_GENERATION;
        boolean regionFlags = worldConfig.useRegions
                && (pre ? global.useRegionsPreCreatureSpawnEvent : global.useRegionsCreatureSpawnEvent);
        if (regionFlags && deniesByRegion(platform, event, natural)) {
            return true;
        }
        return worldConfig.blockGroundSlimes
                && natural
                && isSlime(event)
                && event.getTarget().getY() >= 60;
    }

    private static boolean deniesByRegion(FabricWorldGuardPlatform platform, SpawnEntityEvent event, boolean natural) {
        RegionQuery query = platform.getRegionContainer().createQuery();
        Location location = event.getTarget();
        if (natural && query.queryState(location, null, Flags.MOB_SPAWNING) == StateFlag.State.DENY) {
            return true;
        }
        Set<com.sk89q.worldedit.world.entity.EntityType> denied = query.queryValue(location, null, Flags.DENY_SPAWN);
        com.sk89q.worldedit.world.entity.EntityType type = event.getEffectiveType();
        return denied != null && type != null && denied.contains(type);
    }

    private static boolean isPluginReason(@Nullable EntitySpawnReason reason) {
        return reason == EntitySpawnReason.COMMAND
                || reason == EntitySpawnReason.SPAWN_ITEM_USE
                || reason == EntitySpawnReason.DISPENSER;
    }

    private static boolean isSlime(SpawnEntityEvent event) {
        return nativeType(event) == EntityTypes.SLIME;
    }

    @Nullable
    private static net.minecraft.world.entity.EntityType<?> nativeType(SpawnEntityEvent event) {
        Entity entity = event.getEntity();
        if (entity != null) {
            return entity.getType();
        }
        com.sk89q.worldedit.world.entity.EntityType type = event.getEffectiveType();
        if (type == null) {
            return null;
        }
        return BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(type.id())).orElse(null);
    }
}
