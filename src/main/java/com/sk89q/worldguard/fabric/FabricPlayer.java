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
import com.sk89q.worldedit.world.weather.WeatherType;
import com.sk89q.worldedit.world.weather.WeatherTypes;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.world.level.GameType;

import java.util.Date;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;

/**
 * {@link LocalPlayer} 的 Fabric 实现。
 *
 * <p>与上游的差异：</p>
 * <ul>
 *     <li>逐玩家时间依赖原版能力；26.2 的时间由世界时钟网络状态统一广播，无法按玩家单独下发，
 *     因此这里只记录会话状态（会话 flag 不会报错），并在首次设置时打印一次 WARNING；</li>
 *     <li>逐玩家天气同样只记录会话状态，每次设置 CLEAR/RAIN 时打一条 FINE 级别的说明日志；</li>
 *     <li>原版 26.2 没有"玩家指南针指向"的公开接口，{@link #setCompassTarget(Location)} 为空实现；</li>
 *     <li>饱食度的 exhaustion 只有累加接口，{@link #getExhaustion()} 恒返回 {@code 0F}，
 *     {@link #setExhaustion(float)} 为空实现。</li>
 * </ul>
 */
public class FabricPlayer extends CoreMcPlayer implements LocalPlayer {

    private WeatherType playerWeather;
    private long playerTimeOffset;
    private boolean playerTimeRelative = true;
    private boolean warnedAboutPlayerTime;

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

    @Override
    public boolean hasGroup(String group) {
        return hasPermission("worldguard.group." + group.toLowerCase(Locale.ROOT));
    }

    @Override
    public void kick(String msg) {
        getPlayer().connection.onDisconnect(new DisconnectionDetails(Component.literal(msg)));
    }

    @Override
    public void ban(String msg) {
        ServerPlayer player = getPlayer();
        NameAndId nameAndId = new NameAndId(player.getUUID(), player.getGameProfile().name());
        player.level().getServer().getPlayerList().getBans()
                .add(new UserBanListEntry(nameAndId, new Date(), "WorldGuard", null, msg));
        kick(msg);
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
        warnAboutPlayerWeather();
    }

    @Override
    public void resetPlayerWeather() {
        this.playerWeather = null;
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
        warnAboutPlayerTime();
    }

    @Override
    public void resetPlayerTime() {
        this.playerTimeOffset = 0;
        this.playerTimeRelative = true;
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
        // 26.2 移除了按玩家设置指南针目标的接口，保留空实现以兼容命令逻辑。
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

    private void warnAboutPlayerWeather() {
        if (playerWeather == WeatherTypes.CLEAR || playerWeather == WeatherTypes.RAIN) {
            WorldGuard.logger.log(Level.FINE,
                    "Per-player weather is not supported on Fabric; only session state is tracked for " + getName() + ".");
        }
    }

    private void warnAboutPlayerTime() {
        if (!warnedAboutPlayerTime) {
            warnedAboutPlayerTime = true;
            WorldGuard.logger.log(Level.WARNING,
                    "Per-player time is not supported on Minecraft 26.2 (world clock network states); "
                            + "the time-lock flag will not change the client's time for " + getName() + ".");
        }
    }
}
