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

import com.sk89q.worldedit.coremc.internal.CoreMcPlatform;
import com.sk89q.worldedit.coremc.internal.CoreMcPlayer;
import com.sk89q.worldedit.fabric.FabricAdapter;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.gamemode.GameMode;
import com.sk89q.worldedit.world.gamemode.GameModes;
import com.sk89q.worldedit.world.weather.WeatherType;
import com.sk89q.worldedit.world.weather.WeatherTypes;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import net.astrorbits.worldguard.i18n.CoreMessageLocalizer;
import net.astrorbits.worldguard.i18n.GameplayMessageLocalizer;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.saveddata.WeatherData;

import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

/**
 * {@link LocalPlayer} 的 Fabric 实现。
 *
 * <p>与上游的差异：</p>
 * <ul>
 *     <li>逐玩家时间通过单独下发 {@link ClientboundSetTimePacket} 实现：只改该玩家的世界时钟网络状态，
 *     绝对时间冻结速率，相对时间按世界时钟继续走；</li>
 *     <li>逐玩家天气通过单独下发 {@link ClientboundGameEventPacket} 实现，只影响该玩家的客户端显示；</li>
     *     <li>原版 26.2 没有按玩家设置指南针目标的接口，{@link #setCompassTarget(Location)} 不改变指南针；</li>
 *     <li>饱食度的 exhaustion 只有累加接口，{@link #getExhaustion()} 恒返回 {@code 0F}，
 *     {@link #setExhaustion(float)} 为空实现。</li>
 * </ul>
 */
public class FabricPlayer extends CoreMcPlayer implements LocalPlayer {

    private WeatherType playerWeather;
    private long playerTimeOffset;
    private boolean playerTimeRelative = true;

    /**
     * 包装一个服务端玩家。
     *
     * @param platform Fabric 平台实例
     * @param player 原生玩家
     */
    public FabricPlayer(CoreMcPlatform platform, ServerPlayer player) {
        super(platform, player);
    }

    /**
     * 把原生玩家包装成 {@link LocalPlayer}。
     *
     * @param player 原生玩家
     * @return 包装后的玩家
     */
    public static FabricPlayer wrap(ServerPlayer player) {
        return new FabricPlayer(FabricWorldGuardPlatform.requireWePlatform(), player);
    }

    /**
     * 以玩家界面语言输出一条普通消息。
     *
     * <p>core 的命令实现直接拼接英文句子，这里先交给
     * {@link CoreMessageLocalizer}，未命中再交给 {@link GameplayMessageLocalizer}。
     * 两处都未命中时原样发送。</p>
     *
     * @param message 原始消息
     */
    @Override
    public void print(String message) {
        String locale = getLocale().toString();
        String localized = CoreMessageLocalizer.localize(locale, message);
        if (localized == null) {
            localized = GameplayMessageLocalizer.localizePlain(locale, message);
        }
        super.print(localized != null ? localized : message);
    }

    /**
     * 以玩家界面语言输出一条错误消息。
     *
     * <p>命令失败时由 {@code WGCommandRunner} 调用。异常转换器只把失败包装成
     * {@code CommandException}，不直接调用本方法。替换规则与 {@link #print(String)} 一致。</p>
     *
     * @param message 原始消息
     */
    @Override
    public void printError(String message) {
        String locale = getLocale().toString();
        String localized = CoreMessageLocalizer.localize(locale, message);
        if (localized == null) {
            localized = GameplayMessageLocalizer.localizePlain(locale, message);
        }
        super.printError(localized != null ? localized : message);
    }

    /**
     * 以玩家界面语言输出一条文本组件消息。
     *
     * <p>游戏过程中的固定英文提示先交给 {@link GameplayMessageLocalizer}。它只整句替换内置默认句，
     * 并且跳过带点击或悬停的组件。剩下的单文本组件再交给 {@link CoreMessageLocalizer}。
     * {@code /rg info}、{@code /rg flags} 这类带交互的复合输出因此仍原样发送。</p>
     *
     * @param message 原始组件
     */
    @Override
    public void print(com.sk89q.worldedit.util.formatting.text.Component message) {
        String locale = getLocale().toString();
        com.sk89q.worldedit.util.formatting.text.Component gameplay =
                GameplayMessageLocalizer.localizeComponent(locale, message);
        if (gameplay != null) {
            super.print(gameplay);
            return;
        }
        com.sk89q.worldedit.util.formatting.text.Component localized =
                CoreMessageLocalizer.localizeComponent(locale, message);
        super.print(localized != null ? localized : message);
    }

    /**
     * 原样发送一条文本，内置的游戏默认提示除外。
     *
     * <p>拒绝、进入、离开和建筑权限的默认句会换成带颜色的中文组件。区域数据加载失败、实体清理计数，
     * 以及两条静默的高负载活动提示，换成纯文本中文。自定义句子不替换。玩家语言归一化后不是 {@code zh_cn}，
     * 或 {@link CoreMessageLocalizer#enabled()} 为假时，仍原样发送。</p>
     *
     * @param message 原始文本，可以带颜色码
     */
    @Override
    @Deprecated
    public void printRaw(String message) {
        String locale = getLocale().toString();
        com.sk89q.worldedit.util.formatting.text.Component colored =
                GameplayMessageLocalizer.localizeRawComponent(locale, message);
        if (colored != null) {
            super.print(colored);
            return;
        }
        String localized = GameplayMessageLocalizer.localizePlain(locale, message);
        super.printRaw(localized != null ? localized : message);
    }

    /**
     * 判断玩家是否属于某个权限组。
     *
     * <p>组名按 {@link java.util.Locale#ROOT} 转成小写后查节点 {@code worldguard.group.<小写组名>}，
     * 标识符是 {@code worldguard:group.<小写组名>}。只接受权限模组对该节点的明确授予，
     * OP 等级不表示玩家属于任何组。组名为 {@code null} 或空字符串，
     * 或当前平台不是 {@link FabricWorldGuardPlatform} 时返回 {@code false}。</p>
     *
     * @param group 组名，例如 {@code wg-invincible}
     * @return 拥有对应组节点时返回 {@code true}
     */
    @Override
    public boolean hasGroup(String group) {
        if (group == null || group.isEmpty()) {
            return false;
        }
        String node = "worldguard.group." + group.toLowerCase(Locale.ROOT);
        if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
            return false;
        }
        return platform.getPermissionsProvider().hasNode(getPlayer(), node);
    }

    /**
     * 踢出玩家。
     *
     * <p>黑名单的默认原因按玩家语言替换。其他原因，包括管理员写在黑名单里的 {@code message}，原样显示。</p>
     *
     * @param msg 踢出原因
     */
    @Override
    public void kick(String msg) {
        disconnect(disciplineMessage(msg));
    }

    /**
     * 封禁并踢出玩家。
     *
     * <p>写入封禁列表的原因与踢出画面相同。黑名单默认原因的替换规则与 {@link #kick(String)} 一致。</p>
     *
     * @param msg 封禁原因
     */
    @Override
    public void ban(String msg) {
        String text = disciplineMessage(msg);
        ServerPlayer player = getPlayer();
        NameAndId nameAndId = new NameAndId(player.getUUID(), player.getGameProfile().name());
        player.level().getServer().getPlayerList().getBans()
                .add(new UserBanListEntry(nameAndId, new Date(), "WorldGuard", null, text));
        disconnect(text);
    }

    /**
     * 黑名单默认踢出、封禁句按玩家语言替换；其他原因保持原文。
     *
     * @param msg 踢出或封禁原因
     * @return 给玩家看的原因。{@link #ban(String)} 把同一段文字写入封禁列表；{@link #kick(String)} 只用于断开时的显示
     */
    private String disciplineMessage(String msg) {
        String localized = GameplayMessageLocalizer.localizeDiscipline(getLocale().toString(), msg);
        return localized != null ? localized : msg;
    }

    /**
     * 断开玩家并显示原因。
     *
     * @param msg 已经按玩家语言处理过的原因
     */
    private void disconnect(String msg) {
        getPlayer().connection.onDisconnect(new DisconnectionDetails(Component.literal(msg)));
    }

    @Override
    public double getHealth() {
        return getPlayer().getHealth();
    }

    @Override
    public void setHealth(double health) {
        getPlayer().setHealth((float) Math.max(0, Math.min(getMaxHealth(), health)));
    }

    @Override
    public double getMaxHealth() {
        return getPlayer().getMaxHealth();
    }

    @Override
    public double getFoodLevel() {
        return getPlayer().getFoodData().getFoodLevel();
    }

    @Override
    public void setFoodLevel(double foodLevel) {
        getPlayer().getFoodData().setFoodLevel((int) foodLevel);
    }

    @Override
    public double getSaturation() {
        return getPlayer().getFoodData().getSaturationLevel();
    }

    @Override
    public void setSaturation(double saturation) {
        getPlayer().getFoodData().setSaturation((float) saturation);
    }

    @Override
    public float getExhaustion() {
        return 0F;
    }

    @Override
    public void setExhaustion(float exhaustion) {
        // 26.2 的 FoodData 只提供 addExhaustion(float)，没有 setter，这里保持无操作。
    }

    @Override
    public WeatherType getPlayerWeather() {
        return playerWeather;
    }

    @Override
    public void setPlayerWeather(WeatherType weather) {
        this.playerWeather = weather;
        applyWeather(weather);
    }

    @Override
    public void resetPlayerWeather() {
        this.playerWeather = null;
        ServerPlayer player = getPlayer();
        WeatherData data = player.level().getWeatherData();
        try {
            if (data.isRaining()) {
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.START_RAINING, 0.0F));
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE,
                        player.level().getRainLevel(1.0F)));
            } else {
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.STOP_RAINING, 0.0F));
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, 0.0F));
            }
            player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE,
                    data.isThundering() ? 1.0F : 0.0F));
        } catch (RuntimeException e) {
            WorldGuard.logger.log(Level.FINE, "Failed to reset the per-player weather for " + getName() + ".", e);
        }
    }

    @Override
    public boolean isPlayerTimeRelative() {
        return playerTimeRelative;
    }

    @Override
    public long getPlayerTimeOffset() {
        return playerTimeOffset;
    }

    @Override
    public void setPlayerTime(long time, boolean relative) {
        this.playerTimeOffset = time;
        this.playerTimeRelative = relative;

        ServerPlayer player = getPlayer();
        ServerLevel level = player.level();
        try {
            Registry<WorldClock> clocks = level.getServer().registryAccess().lookupOrThrow(Registries.WORLD_CLOCK);
            Holder<WorldClock> overworldClock = clocks.getOrThrow(WorldClocks.OVERWORLD);
            long currentTicks = level.clockManager().getTotalTicks(overworldClock);
            long targetTicks = relative ? currentTicks + time : time;
            float rate = relative ? 1.0F : 0.0F;
            player.connection.send(new ClientboundSetTimePacket(
                    level.getGameTime(),
                    Map.of(overworldClock, new ClockNetworkState(targetTicks, 0.0F, rate))));
        } catch (RuntimeException e) {
            WorldGuard.logger.log(Level.FINE, "Failed to apply the per-player time for " + getName() + ".", e);
        }
    }

    @Override
    public void resetPlayerTime() {
        this.playerTimeOffset = 0;
        this.playerTimeRelative = true;
        ServerPlayer player = getPlayer();
        try {
            player.connection.send(player.level().clockManager().createFullSyncPacket());
        } catch (RuntimeException e) {
            WorldGuard.logger.log(Level.FINE, "Failed to reset the per-player time for " + getName() + ".", e);
        }
    }

    @Override
    public int getFireTicks() {
        return getPlayer().getRemainingFireTicks();
    }

    @Override
    public void setFireTicks(int fireTicks) {
        getPlayer().setRemainingFireTicks(fireTicks);
    }

    @Override
    public void setCompassTarget(Location location) {
        // 26.2 没有按玩家改指南针目标的接口。此方法不改变指南针。
    }

    /**
     * 合并物品栏中组件相同、且最大堆叠大于 1 的物品。
     *
     * <p>从前往后扫描。后面的堆叠把数量补进前面还有空位的同类堆叠。
     * 每个交出过数量的格子只计 1 组，即使它先后补进多个未满格子。
     * 补完后数量为 0 的格子换成空物品。两格合成一格时返回 1。
     * 没有可以合并的堆叠时返回 0。改完后同步当前打开的容器。</p>
     *
     * @return 被并入其它堆叠的源堆叠个数
     */
    int compactInventory() {
        ServerPlayer player = getPlayer();
        net.minecraft.world.entity.player.Inventory inventory = player.getInventory();
        int size = inventory.getContainerSize();
        boolean[] contributed = new boolean[size];
        int merged = 0;
        for (int i = 0; i < size; i++) {
            ItemStack base = inventory.getItem(i);
            if (base.isEmpty() || base.getMaxStackSize() <= 1 || base.getCount() >= base.getMaxStackSize()) {
                continue;
            }
            for (int j = i + 1; j < size; j++) {
                ItemStack extra = inventory.getItem(j);
                if (extra.isEmpty() || !ItemStack.isSameItemSameComponents(base, extra)) {
                    continue;
                }
            int room = base.getMaxStackSize() - base.getCount();
            if (room <= 0) {
                break;
            }
            int move = Math.min(room, extra.getCount());
            if (move <= 0) {
                continue;
            }
            base.setCount(base.getCount() + move);
            extra.shrink(move);
            if (!contributed[j]) {
                contributed[j] = true;
                merged++;
            }
            if (extra.isEmpty()) {
                inventory.setItem(j, ItemStack.EMPTY);
            }
            if (base.getCount() >= base.getMaxStackSize()) {
                break;
            }
            }
        }
        player.containerMenu.broadcastChanges();
        return merged;
    }

    @Override
    public void sendTitle(String title, String subtitle) {
        int[] times = WorldGuard.getInstance().getPlatform().getGlobalStateManager()
                .get(getWorld()).forceDefaultTitleTimes
                ? new int[]{10, 70, 20}
                : new int[]{-1, -1, -1};

        ServerPlayer player = getPlayer();
        player.connection.send(new ClientboundSetTitlesAnimationPacket(times[0], times[1], times[2]));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title)));
        if (subtitle != null && !subtitle.isEmpty()) {
            player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(subtitle)));
        }
    }

    @Override
    public void resetFallDistance() {
        getPlayer().resetFallDistance();
    }

    @Override
    public void teleport(Location location, String successMessage, String failMessage) {
        try {
            ServerLevel level = location.getExtent() == null
                    ? getPlayer().level()
                    : FabricAdapter.get().toNativeWorld((com.sk89q.worldedit.world.World) location.getExtent());

            getPlayer().teleportTo(level, location.getX(), location.getY(), location.getZ(), Set.of(),
                    location.getYaw(), location.getPitch(), false);

            if (successMessage != null) {
                print(successMessage);
            }
        } catch (Exception e) {
            if (failMessage != null) {
                printError(failMessage);
            }
        }
    }

    /**
     * 返回该玩家当前的原生游戏模式。
     *
     * @return 原生游戏模式
     */
    public GameType getNativeGameMode() {
        return getPlayer().gameMode();
    }

    /**
     * 返回该玩家的 WorldEdit 游戏模式。
     *
     * <p>父类的默认实现不支持读写游戏模式，会话里的 game-mode flag 依赖本方法。</p>
     *
     * @return WorldEdit 游戏模式
     */
    @Override
    public GameMode getGameMode() {
        GameMode mode = GameModes.get(getPlayer().gameMode().getName());
        return mode != null ? mode : super.getGameMode();
    }

    /**
     * 设置该玩家的游戏模式。
     *
     * @param gameMode 目标游戏模式
     */
    @Override
    public void setGameMode(GameMode gameMode) {
        if (gameMode == null) {
            return;
        }

        GameType type = switch (gameMode.getId()) {
            case "creative" -> GameType.CREATIVE;
            case "adventure" -> GameType.ADVENTURE;
            case "spectator" -> GameType.SPECTATOR;
            default -> GameType.SURVIVAL;
        };
        boolean changed = getPlayer().setGameMode(type);
        org.slf4j.LoggerFactory.getLogger("WorldGuardFabric").info(
                "[wgf-gm] set {} -> {} changed={} current={}",
                getPlayer().getName().getString(), gameMode.getId(), changed, getPlayer().gameMode());
    }

    /**
     * 把会话天气锁定的值下发给该玩家的客户端。
     *
     * @param weather 目标天气，{@code null} 表示不处理
     */
    private void applyWeather(WeatherType weather) {
        if (weather == null) {
            return;
        }
        ServerPlayer player = getPlayer();
        try {
            if (weather == WeatherTypes.CLEAR) {
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.STOP_RAINING, 0.0F));
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, 0.0F));
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, 0.0F));
            } else if (weather == WeatherTypes.RAIN || weather == WeatherTypes.THUNDER_STORM) {
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.START_RAINING, 0.0F));
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, 1.0F));
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE,
                        weather == WeatherTypes.THUNDER_STORM ? 1.0F : 0.0F));
            }
        } catch (RuntimeException e) {
            WorldGuard.logger.log(Level.FINE, "Failed to apply the per-player weather for " + getName() + ".", e);
        }
    }
}
