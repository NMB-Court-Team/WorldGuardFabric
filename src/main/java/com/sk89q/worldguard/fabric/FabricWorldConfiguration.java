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

package com.sk89q.worldguard.fabric;

import com.sk89q.util.yaml.YAMLFormat;
import com.sk89q.util.yaml.YAMLProcessor;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.util.report.Unreported;
import com.sk89q.worldedit.world.entity.EntityType;
import com.sk89q.worldedit.world.entity.EntityTypes;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.blacklist.Blacklist;
import com.sk89q.worldguard.blacklist.BlacklistLoggerHandler;
import com.sk89q.worldguard.blacklist.logger.ConsoleHandler;
import com.sk89q.worldguard.blacklist.logger.DatabaseHandler;
import com.sk89q.worldguard.blacklist.logger.FileHandler;
import com.sk89q.worldguard.chest.ChestProtection;
import com.sk89q.worldguard.commands.CommandUtils;
import com.sk89q.worldguard.config.YamlWorldConfiguration;
import com.sk89q.worldguard.fabric.chest.FabricSignChestProtection;
import org.yaml.snakeyaml.error.YAMLException;

import javax.annotation.Nullable;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;

/**
 * 单个世界的配置实现，对应上游的 {@code BukkitWorldConfiguration}。
 *
 * <p>{@code regions.use-paper-entity-origin} 属 Paper 专有行为，读取时忽略。</p>
 */
public class FabricWorldConfiguration extends YamlWorldConfiguration {

    @Unreported
    private final String worldName;

    /** 告示牌箱子保护判定器，配置关闭时不会被调用。 */
    @Unreported
    private final ChestProtection chestProtection = new FabricSignChestProtection();

    /**
     * 构造某个世界的配置对象。
     *
     * <p>首次访问世界时会从 jar 内复制 {@code config_world.yml} 与 {@code blacklist.txt} 的默认副本，
     * 随后读取该世界的 YAML。单个世界文件里的键会覆盖主配置 {@code config.yml} 中的同名键。</p>
     *
     * @param worldFolder 该世界的数据目录（{@code worlds/<world>}）
     * @param worldName 世界的存储名（维度限定的世界名，如 {@code world}、{@code world_nether}；同时决定 {@code worlds/<name>} 目录）
     * @param parentConfig 主配置
     */
    public FabricWorldConfiguration(Path worldFolder, String worldName, YAMLProcessor parentConfig) {
        File baseFolder = worldFolder.toFile();
        File configFile = new File(baseFolder, "config.yml");
        blacklistFile = new File(baseFolder, "blacklist.txt");

        this.worldName = worldName;
        this.parentConfig = parentConfig;

        try {
            FabricResources.copyIfMissing(configFile.toPath(), "/defaults/config_world.yml");
            FabricResources.copyIfMissing(blacklistFile.toPath(), "/defaults/blacklist.txt");
        } catch (IOException e) {
            log.log(Level.SEVERE, "Failed to unpack default world configuration for '" + worldName + "': " + e.getMessage(), e);
        }

        config = new YAMLProcessor(configFile, true, YAMLFormat.EXTENDED);
        loadConfiguration();

        if (summaryOnStart) {
            log.info("Loaded configuration for world '" + worldName + "'");
        }
    }

    @Override
    public void loadConfiguration() {
        try {
            config.load();
        } catch (IOException e) {
            log.log(Level.SEVERE, "Error reading configuration for world " + worldName + ": ", e);
        } catch (YAMLException e) {
            log.severe("Error parsing configuration for world " + worldName + ". ");
            throw e;
        }

        boolean needParentSave = false;

        summaryOnStart = getBoolean("summary-on-start", true);
        opPermissions = getBoolean("op-permissions", true);

        buildPermissions = getBoolean("build-permission-nodes.enable", false);
        buildPermissionDenyMessage = CommandUtils.replaceColorMacros(
                getString("build-permission-nodes.deny-message", "&eSorry, but you are not permitted to do that here."));

        strictEntitySpawn = getBoolean("event-handling.block-entity-spawns-with-untraceable-cause", false);
        ignoreHopperMoveEvents = getBoolean("event-handling.ignore-hopper-item-move-events", false);
        breakDeniedHoppers = getBoolean("event-handling.break-hoppers-on-denied-move", true);
        interactionWhitelist = resourceIds(getStringList("event-handling.interaction-whitelist", null));
        useAtFeetItems = resourceIds(getStringList("event-handling.emit-block-use-at-feet", null));

        itemDurability = getBoolean("protection.item-durability", true);
        removeInfiniteStacks = getBoolean("protection.remove-infinite-stacks", false);
        disableExpDrops = getBoolean("protection.disable-xp-orb-drops", false);
        needParentSave |= removeProperty("protection.disable-obsidian-generators");
        useMaxPriorityAssociation = getBoolean("protection.use-max-priority-association", false);

        blockedPotions = resourceIds(getStringList("gameplay.block-potions", null));
        blockPotionsAlways = getBoolean("gameplay.block-potions-overly-reliably", false);
        disableConduitEffects = getBoolean("gameplay.disable-conduit-effects", false);

        // simulation.sponge.enable 为 true 时只打印弃用警告，不吸水。
        // 为 false 时不打印，并在保存时去掉整个 simulation 节。redstone 不改变海绵。
        simulateSponge = getBoolean("simulation.sponge.enable", false);
        spongeRadius = Math.max(1, getInt("simulation.sponge.radius", 3)) - 1;
        redstoneSponges = getBoolean("simulation.sponge.redstone", false);
        if (simulateSponge) {
            log.warning("Sponge simulation is deprecated for removal in a future version. We recommend using CraftBook's sponge simulation instead.");
        } else {
            needParentSave |= removeProperty("simulation");
        }

        pumpkinScuba = getBoolean("default.pumpkin-scuba", false);
        disableHealthRegain = getBoolean("default.disable-health-regain", false);

        noPhysicsGravel = getBoolean("physics.no-physics-gravel", false);
        noPhysicsSand = getBoolean("physics.no-physics-sand", false);
        ropeLadders = getBoolean("physics.vine-like-rope-ladders", false);
        allowPortalAnywhere = getBoolean("physics.allow-portal-anywhere", false);
        preventWaterDamage = new HashSet<>(convertLegacyBlocks(getStringList("physics.disable-water-damage-blocks", null)));

        blockTNTExplosions = getBoolean("ignition.block-tnt", false);
        blockTNTBlockDamage = getBoolean("ignition.block-tnt-block-damage", false);
        blockLighter = getBoolean("ignition.block-lighter", false);

        preventLavaFire = getBoolean("fire.disable-lava-fire-spread", false);
        disableFireSpread = getBoolean("fire.disable-all-fire-spread", false);
        disableFireSpreadBlocks = new HashSet<>(convertLegacyBlocks(getStringList("fire.disable-fire-spread-blocks", null)));
        allowedLavaSpreadOver = new HashSet<>(convertLegacyBlocks(getStringList("fire.lava-spread-blocks", null)));

        blockCreeperExplosions = getBoolean("mobs.block-creeper-explosions", false);
        blockCreeperBlockDamage = getBoolean("mobs.block-creeper-block-damage", false);
        blockWitherExplosions = getBoolean("mobs.block-wither-explosions", false);
        blockWitherBlockDamage = getBoolean("mobs.block-wither-block-damage", false);
        blockWitherSkullExplosions = getBoolean("mobs.block-wither-skull-explosions", false);
        blockWitherSkullBlockDamage = getBoolean("mobs.block-wither-skull-block-damage", false);
        blockEnderDragonBlockDamage = getBoolean("mobs.block-enderdragon-block-damage", false);
        blockEnderDragonPortalCreation = getBoolean("mobs.block-enderdragon-portal-creation", false);
        blockFireballExplosions = getBoolean("mobs.block-fireball-explosions", false);
        blockFireballBlockDamage = getBoolean("mobs.block-fireball-block-damage", false);
        blockWindChargeExplosions = getBoolean("mobs.block-windcharge-explosions", false);
        antiWolfDumbness = getBoolean("mobs.anti-wolf-dumbness", false);
        allowTamedSpawns = getBoolean("mobs.allow-tamed-spawns", true);
        disableEndermanGriefing = getBoolean("mobs.disable-enderman-griefing", false);
        disableSnowmanTrails = getBoolean("mobs.disable-snowman-trails", false);
        blockEntityPaintingDestroy = getBoolean("mobs.block-painting-destroy", false);
        blockEntityItemFrameDestroy = getBoolean("mobs.block-item-frame-destroy", false);
        blockEntityArmorStandDestroy = getBoolean("mobs.block-armor-stand-destroy", false);
        blockPluginSpawning = getBoolean("mobs.block-plugin-spawning", true);
        blockGroundSlimes = getBoolean("mobs.block-above-ground-slimes", false);
        blockOtherExplosions = getBoolean("mobs.block-other-explosions", false);
        blockZombieDoorDestruction = getBoolean("mobs.block-zombie-door-destruction", false);
        blockEntityVehicleEntry = getBoolean("mobs.block-vehicle-entry", false);

        disableFallDamage = getBoolean("player-damage.disable-fall-damage", false);
        disableLavaDamage = getBoolean("player-damage.disable-lava-damage", false);
        disableFireDamage = getBoolean("player-damage.disable-fire-damage", false);
        disableLightningDamage = getBoolean("player-damage.disable-lightning-damage", false);
        disableDrowningDamage = getBoolean("player-damage.disable-drowning-damage", false);
        disableSuffocationDamage = getBoolean("player-damage.disable-suffocation-damage", false);
        disableContactDamage = getBoolean("player-damage.disable-contact-damage", false);
        teleportOnSuffocation = getBoolean("player-damage.teleport-on-suffocation", false);
        disableVoidDamage = getBoolean("player-damage.disable-void-damage", false);
        teleportOnVoid = getBoolean("player-damage.teleport-on-void-falling", false);
        safeFallOnVoid = getBoolean("player-damage.reset-fall-on-void-teleport", false);
        disableExplosionDamage = getBoolean("player-damage.disable-explosion-damage", false);
        disableMobDamage = getBoolean("player-damage.disable-mob-damage", false);
        disableDeathMessages = getBoolean("player-damage.disable-death-messages", false);

        signChestProtection = getBoolean("chest-protection.enable", false);
        disableSignChestProtectionCheck = getBoolean("chest-protection.disable-off-check", true);

        disableCreatureCropTrampling = getBoolean("crops.disable-creature-trampling", false);
        disablePlayerCropTrampling = getBoolean("crops.disable-player-trampling", false);

        disableCreatureTurtleEggTrampling = getBoolean("turtle-egg.disable-creature-trampling", false);
        disablePlayerTurtleEggTrampling = getBoolean("turtle-egg.disable-player-trampling", false);
        disableCreatureSnifferEggTrampling = getBoolean("sniffer-egg.disable-creature-trampling", false);
        disablePlayerSnifferEggTrampling = getBoolean("sniffer-egg.disable-player-trampling", false);

        disallowedLightningBlocks = new HashSet<>(convertLegacyBlocks(getStringList("weather.prevent-lightning-strike-blocks", null)));
        preventLightningFire = getBoolean("weather.disable-lightning-strike-fire", false);
        disableThunder = getBoolean("weather.disable-thunderstorm", false);
        disableWeather = getBoolean("weather.disable-weather", false);
        disablePigZap = getBoolean("weather.disable-pig-zombification", false);
        disableVillagerZap = getBoolean("weather.disable-villager-witchification", false);
        disableCreeperPower = getBoolean("weather.disable-powered-creepers", false);
        alwaysRaining = getBoolean("weather.always-raining", false);
        alwaysThundering = getBoolean("weather.always-thundering", false);

        disableMushroomSpread = getBoolean("dynamics.disable-mushroom-spread", false);
        disableIceMelting = getBoolean("dynamics.disable-ice-melting", false);
        disableSnowMelting = getBoolean("dynamics.disable-snow-melting", false);
        disableSnowFormation = getBoolean("dynamics.disable-snow-formation", false);
        disableIceFormation = getBoolean("dynamics.disable-ice-formation", false);
        disableLeafDecay = getBoolean("dynamics.disable-leaf-decay", false);
        disableGrassGrowth = getBoolean("dynamics.disable-grass-growth", false);
        disableMyceliumSpread = getBoolean("dynamics.disable-mycelium-spread", false);
        disableVineGrowth = getBoolean("dynamics.disable-vine-growth", false);
        disableRockGrowth = getBoolean("dynamics.disable-rock-growth", false);
        disableSculkGrowth = getBoolean("dynamics.disable-sculk-growth", false);
        disableCropGrowth = getBoolean("dynamics.disable-crop-growth", false);
        disableSoilDehydration = getBoolean("dynamics.disable-soil-dehydration", false);
        disableSoilMoistureChange = getBoolean("dynamics.disable-soil-moisture-change", false);
        disableCoralBlockFade = getBoolean("dynamics.disable-coral-block-fade", false);
        disableCopperBlockFade = getBoolean("dynamics.disable-copper-block-fade", false);
        disableLavaHarden = getBoolean("dynamics.disable-lava-harden", false);
        allowedSnowFallOver = new HashSet<>(convertLegacyBlocks(getStringList("dynamics.snow-fall-blocks", null)));

        useRegions = getBoolean("regions.enable", true);
        regionInvinciblityRemovesMobs = getBoolean("regions.invincibility-removes-mobs", false);
        regionCancelEmptyChatEvents = getBoolean("regions.cancel-chat-without-recipients", true);
        regionNetherPortalProtection = getBoolean("regions.nether-portal-protection", true);
        forceDefaultTitleTimes = config.getBoolean("regions.titles-always-use-default-times", true);
        fakePlayerBuildOverride = getBoolean("regions.fake-player-build-override", true);
        explosionFlagCancellation = getBoolean("regions.explosion-flags-block-entity-damage", true);
        highFreqFlags = getBoolean("regions.high-frequency-flags", false);
        checkLiquidFlow = getBoolean("regions.protect-against-liquid-flow", false);
        String wandId = convertLegacyItem(getString("regions.wand", "minecraft:leather"));
        // 注册表尚未填充时转换会返回 null，此时保留配置里的原始字符串，避免区域棒静默失效。
        regionWand = wandId != null ? wandId : getString("regions.wand", "minecraft:leather");
        maxClaimVolume = getInt("regions.max-claim-volume", 30000);
        claimOnlyInsideExistingRegions = getBoolean("regions.claim-only-inside-existing-regions", false);
        setParentOnClaim = getString("regions.set-parent-on-claim", "");
        boundedLocationFlags = getBoolean("regions.location-flags-only-inside-regions", false);

        maxRegionCountPerPlayer = getInt("regions.max-region-count-per-player.default", 7);
        maxRegionCounts = new HashMap<>();
        maxRegionCounts.put(null, maxRegionCountPerPlayer);

        for (String key : getKeys("regions.max-region-count-per-player")) {
            if (!key.equalsIgnoreCase("default")) {
                Object val = getProperty("regions.max-region-count-per-player." + key);
                if (val instanceof Number) {
                    maxRegionCounts.put(key, ((Number) val).intValue());
                }
            }
        }

        blockCreatureSpawn = new HashSet<>();
        for (String creatureName : getStringList("mobs.block-creature-spawn", null)) {
            EntityType creature = EntityTypes.get(creatureName.toLowerCase());

            if (creature == null) {
                log.warning("Unknown entity type '" + creatureName + "'");
            } else {
                blockCreatureSpawn.add(creature);
            }
        }

        loadBlacklist();

        if (summaryOnStart) {
            log.log(Level.INFO, blockTNTExplosions
                    ? "(" + worldName + ") TNT ignition is blocked."
                    : "(" + worldName + ") TNT ignition is PERMITTED.");
            log.log(Level.INFO, blockLighter
                    ? "(" + worldName + ") Lighters are blocked."
                    : "(" + worldName + ") Lighters are PERMITTED.");
            log.log(Level.INFO, preventLavaFire
                    ? "(" + worldName + ") Lava fire is blocked."
                    : "(" + worldName + ") Lava fire is PERMITTED.");

            if (disableFireSpread) {
                log.log(Level.INFO, "(" + worldName + ") All fire spread is disabled.");
            } else if (!disableFireSpreadBlocks.isEmpty()) {
                log.log(Level.INFO, "(" + worldName + ") Fire spread is limited to "
                        + disableFireSpreadBlocks.size() + " block types.");
            } else {
                log.log(Level.INFO, "(" + worldName + ") Fire spread is UNRESTRICTED.");
            }
        }

        config.setHeader(CONFIG_HEADER);

        config.save();
        if (needParentSave) {
            parentConfig.save();
        }
    }

    /**
     * 读取该世界的 {@code blacklist.txt}，并按配置挂上控制台 / 文件 / 数据库日志处理器。
     */
    private void loadBlacklist() {
        boolean useBlacklistAsWhitelist = getBoolean("blacklist.use-as-whitelist", false);
        boolean logConsole = getBoolean("blacklist.logging.console.enable", true);
        boolean logDatabase = getBoolean("blacklist.logging.database.enable", false);
        String dsn = getString("blacklist.logging.database.dsn", "jdbc:postgresql://localhost/minecraft");
        String user = getString("blacklist.logging.database.user", "postgres");
        String pass = getString("blacklist.logging.database.pass", "");
        String table = getString("blacklist.logging.database.table", "blacklist_events");
        boolean logFile = getBoolean("blacklist.logging.file.enable", false);
        String logFilePattern = getString("blacklist.logging.file.path", "worldguard/logs/%Y-%m-%d.log");
        int logFileCacheSize = Math.max(1, getInt("blacklist.logging.file.open-files", 10));

        try {
            if (blacklist != null) {
                blacklist.getLogger().close();
            }

            Blacklist blist = new Blacklist(useBlacklistAsWhitelist);
            blist.load(blacklistFile);

            if (blist.isEmpty()) {
                this.blacklist = null;
                return;
            }

            this.blacklist = blist;
            if (summaryOnStart) {
                log.log(Level.INFO, "({0}) Blacklist loaded with {1} entries.",
                        new Object[]{worldName, blacklist.getItemCount()});
            }

            BlacklistLoggerHandler blacklistLogger = blist.getLogger();

            if (logDatabase) {
                blacklistLogger.addHandler(new DatabaseHandler(dsn, user, pass, table, worldName, log));
            }
            if (logConsole) {
                blacklistLogger.addHandler(new ConsoleHandler(worldName, log));
            }
            if (logFile) {
                blacklistLogger.addHandler(new FileHandler(logFilePattern, logFileCacheSize, worldName, log));
            }
        } catch (FileNotFoundException e) {
            log.log(Level.WARNING, "WorldGuard blacklist does not exist.");
        } catch (IOException e) {
            log.log(Level.WARNING, "Could not load WorldGuard blacklist: " + e.getMessage());
        }
    }

    /**
     * 删除已经废弃的配置键；主配置里存在时返回 true，提示调用方回写主配置。
     */
    private boolean removeProperty(String prop) {
        if (config.getProperty(prop) != null) {
            config.removeProperty(prop);
        }
        if (parentConfig.getProperty(prop) != null) {
            parentConfig.removeProperty(prop);
            return true;
        }
        return false;
    }

    /**
     * 把配置里的资源标识收成小写集合。
     *
     * <p>没有命名空间的值补上 {@code minecraft:}。空串忽略。</p>
     *
     * @param values 配置中的原始字符串
     * @return 规范化后的标识
     */
    private static Set<String> resourceIds(@Nullable List<String> values) {
        Set<String> ids = new HashSet<>();
        if (values == null) {
            return ids;
        }
        for (String value : values) {
            if (value == null) {
                continue;
            }
            String text = value.trim().toLowerCase(Locale.ROOT);
            if (text.isEmpty()) {
                continue;
            }
            if (!text.contains(":")) {
                text = "minecraft:" + text;
            }
            ids.add(text);
        }
        return ids;
    }

    /**
     * 返回该对象对应的世界存储名。
     *
     * @return 维度限定的世界名（如 {@code world}、{@code world_nether}）
     */
    public String getWorldName() {
        return worldName;
    }

    /**
     * 判断某个位置是否处于告示牌箱子保护范围内。
     *
     * <p>玩家拥有 {@code worldguard.chest-protection.override} 或
     * {@code worldguard.override.chest-protection} 时直接放行。</p>
     *
     * @param block 要检查的位置（箱子或方块）
     * @param player 触发操作的玩家，可能为 {@code null}
     * @return 是否被保护
     */
    public boolean isChestProtected(Location block, @Nullable LocalPlayer player) {
        if (!signChestProtection) {
            return false;
        }
        if (player != null && (player.hasPermission("worldguard.chest-protection.override")
                || player.hasPermission("worldguard.override.chest-protection"))) {
            return false;
        }
        return chestProtection.isProtected(block, player);
    }

    /**
     * 判断某个位置是否处于告示牌箱子保护范围内，不附带玩家。
     *
     * @param block 要检查的位置
     * @return 是否被保护
     */
    public boolean isChestProtected(Location block) {
        return signChestProtection && chestProtection.isProtected(block, null);
    }

    /**
     * 判断某个位置是否禁止放置箱子（周围有别人的 {@code [Lock]} 告示牌时禁止）。
     *
     * @param block 要放置箱子的位置
     * @param player 触发放置的玩家
     * @return {@code true} 表示禁止在此放置箱子
     */
    public boolean isChestProtectedPlacement(Location block, LocalPlayer player) {
        if (!signChestProtection) {
            return false;
        }
        if (player.hasPermission("worldguard.chest-protection.override")
                || player.hasPermission("worldguard.override.chest-protection")) {
            return false;
        }
        return chestProtection.isProtectedPlacement(block, player);
    }

    /**
     * 判断某个位置相邻的箱子是否被保护。
     *
     * @param block 要检查的位置
     * @param player 触发操作的玩家
     * @return 是否被保护
     */
    public boolean isAdjacentChestProtected(Location block, LocalPlayer player) {
        if (!signChestProtection) {
            return false;
        }
        if (player.hasPermission("worldguard.chest-protection.override")
                || player.hasPermission("worldguard.override.chest-protection")) {
            return false;
        }
        return chestProtection.isAdjacentChestProtected(block, player);
    }

    /**
     * 取得箱子保护判定器。
     *
     * @return 箱子保护判定器
     */
    public ChestProtection getChestProtection() {
        return chestProtection;
    }
}
