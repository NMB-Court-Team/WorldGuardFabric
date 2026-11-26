package com.sk89q.worldguard.fabric;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * 区域拒绝时给玩家看的边界粒子。
 *
 * <p>全局 {@code use-particle-effects} 为 {@code false} 时不生成粒子。
 * 为 {@code true} 时，在包含该位置的最高优先级实体区域上，离拒绝点最近的一面生成红色尘土。
 * 该位置只有 {@code __global__} 时，粒子出现在被拒绝的方块上。
 * 只发给这名玩家。查询失败时不生成粒子，拒绝本身仍然有效。</p>
 */
public final class FabricBoundaryEffects {

    private FabricBoundaryEffects() {
    }

    /**
     * 向这名玩家显示一次拒绝的边界。
     *
     * <p>调用方负责跳过静默拒绝和非玩家原因。粒子不受拒绝文字的 500 毫秒节流影响。</p>
     *
     * @param player 看到拒绝的玩家
     * @param location 被拒绝的位置
     */
    public static void show(ServerPlayer player, Location location) {
        if (player == null || location == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (!effectsEnabled()) {
            return;
        }
        try {
            double x = location.getX();
            double y = location.getY();
            double z = location.getZ();
            ProtectedRegion region = highestRegion(location);
            if (region == null) {
                spawn(level, player, x, y, z);
                return;
            }
            BlockVector3 min = region.getMinimumPoint();
            BlockVector3 max = region.getMaximumPoint();
            double minX = min.x();
            double minY = min.y();
            double minZ = min.z();
            double maxX = max.x() + 1.0;
            double maxY = max.y() + 1.0;
            double maxZ = max.z() + 1.0;
            double cx = clamp(x, minX, maxX);
            double cy = clamp(y, minY, maxY);
            double cz = clamp(z, minZ, maxZ);
            int face = closestFace(cx - minX, maxX - cx, cy - minY, maxY - cy, cz - minZ, maxZ - cz);
            double px = cx;
            double py = cy;
            double pz = cz;
            if (face == 0) {
                px = minX;
            } else if (face == 1) {
                px = maxX;
            } else if (face == 2) {
                py = minY;
            } else if (face == 3) {
                py = maxY;
            } else if (face == 4) {
                pz = minZ;
            } else {
                pz = maxZ;
            }
            for (int i = -2; i <= 2; i++) {
                double ox = px;
                double oy = py;
                double oz = pz;
                double shift = i * 0.45;
                if (face <= 1) {
                    oz += shift;
                } else {
                    ox += shift;
                }
                spawn(level, player, ox, oy, oz);
            }
        } catch (RuntimeException ignored) {
            // 粒子失败不影响这次拒绝。
        }
    }

    /**
     * 全局 {@code use-particle-effects} 为 {@code true} 时返回 {@code true}。
     * 平台未就绪或读取失败时返回 {@code false}。
     *
     * @return 需要生成粒子时返回 {@code true}
     */
    private static boolean effectsEnabled() {
        try {
            if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
                return false;
            }
            return platform.getGlobalStateManager().particleEffects;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 取包含该位置、优先级最高的实体区域。没有实体区域时返回 {@code null}。
     *
     * @param location 被拒绝的位置
     * @return 用于画边界的区域；只有全局区域时返回 {@code null}
     */
    private static ProtectedRegion highestRegion(Location location) {
        if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
            return null;
        }
        RegionQuery query = platform.getRegionContainer().createQuery();
        ApplicableRegionSet set = query.getApplicableRegions(location);
        ProtectedRegion best = null;
        for (ProtectedRegion region : set) {
            if (!region.isPhysicalArea()) {
                continue;
            }
            if (best == null || region.getPriority() >= best.getPriority()) {
                best = region;
            }
        }
        return best;
    }

    /**
     * 六个距离依次是西、东、下、上、北、南，返回最小的那个面。
     * 距离相同则保留先出现的面。
     *
     * @param west 到西面的距离
     * @param east 到东面的距离
     * @param down 到下面的距离
     * @param up 到上面的距离
     * @param north 到北面的距离
     * @param south 到南面的距离
     * @return 0 到 5，依次对应西、东、下、上、北、南
     */
    private static int closestFace(double west, double east, double down, double up, double north, double south) {
        double[] distances = {west, east, down, up, north, south};
        int face = 0;
        for (int i = 1; i < distances.length; i++) {
            if (distances[i] < distances[face]) {
                face = i;
            }
        }
        return face;
    }

    /**
     * 把坐标夹到区域边界盒内，便于计算点在盒内时离哪一面最近。
     *
     * @param value 原坐标
     * @param min 边界盒这一轴的较小值
     * @param max 边界盒这一轴的较大值
     * @return 夹紧后的坐标
     */
    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(value, max));
    }

    /**
     * 向这名玩家发送一粒红色尘土。距离超过 32 格也发送。
     *
     * @param level 玩家所在世界
     * @param player 接收粒子的玩家
     * @param x 粒子坐标
     * @param y 粒子坐标
     * @param z 粒子坐标
     */
    private static void spawn(ServerLevel level, ServerPlayer player, double x, double y, double z) {
        level.sendParticles(player, DustParticleOptions.REDSTONE, true, false, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
    }
}
