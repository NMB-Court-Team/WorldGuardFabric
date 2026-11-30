package net.astrorbits.worldguard.dynamics;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.config.WorldConfiguration;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import com.sk89q.worldguard.fabric.util.FabricWorlds;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 按世界保存方块动态开关的区块段快照。
 *
 * <p>代数在区域增删、改旗标、改优先级或改父区域时加一。下一次主线程查询碰到某个
 * 16×16×16 段才重算该段。只在服务端主线程读写，不加锁。</p>
 *
 * <p>一段只有三种结果：整个世界都没人设置这些开关，或这段与相关区域都不相交，则与原版相同；
 * 段内每格结论一致时共用一份剖面；边界段第一次使用时对 4096 格各做一次包含判断，
 * 每格只记录用哪一份剖面。叶子豁免写在剖面里，不写进坐标。</p>
 */
public final class SectionUpdateCache {

    private static int epoch;
    private static final Map<String, WorldCache> WORLDS = new HashMap<>();

    private SectionUpdateCache() {
    }

    /**
     * 区域数据变了。下一次碰到某一段时按新代数重算。
     *
     * <p>只在服务端主线程调用。连续调用只会让代数增加，不会立刻重算。</p>
     */
    public static void bump() {
        epoch++;
    }

    /**
     * 当前代数。玩家附近的冻结掩码用它判断要不要重发。
     *
     * @return 从 0 开始的代数
     */
    public static int epoch() {
        return epoch;
    }

    /**
     * 该格的这个开关是否为有效拒绝。
     *
     * <p>只对 {@link ServerLevel} 生效。客户端、地形生成用的世界，以及没参与继承的开关，都返回 {@code false}。
     * 平台未装配、世界未启用区域或查询失败时也返回 {@code false}，表示不拦截。
     * 世界配置不在这里判断，调用方要先看配置。</p>
     *
     * @param level 世界
     * @param pos 方块坐标
     * @param flag 参与继承的开关
     * @return 有效值是拒绝时返回 {@code true}
     */
    public static boolean denies(Level level, BlockPos pos, StateFlag flag) {
        if (!(level instanceof ServerLevel serverLevel) || pos == null) {
            return false;
        }
        int bit = BlockUpdateRules.bit(flag);
        if (bit == 0) {
            return false;
        }
        return (profileAt(serverLevel, pos) & bit) != 0;
    }

    /**
     * 这一段里 {@code block-update} 被拒绝的格子。
     *
     * <p>返回 {@code null} 表示整段都允许。返回空数组表示整段都拒绝。
     * 返回 512 字节时，第 {@code i} 格对应字节 {@code i >> 3} 的第 {@code i & 7} 位；
     * 格序是 {@code ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)}。</p>
     *
     * @param level 世界
     * @param sectionX 段的区块 X
     * @param sectionY 段的区块 Y
     * @param sectionZ 段的区块 Z
     * @return 冻结掩码；整段允许时返回 {@code null}
     */
    @Nullable
    public static byte[] blockUpdateMask(ServerLevel level, int sectionX, int sectionY, int sectionZ) {
        SectionVerdict verdict = verdict(level, sectionX, sectionY, sectionZ);
        int bit = BlockUpdateRules.bit(Flags.BLOCK_UPDATE);
        if (verdict.cells == null) {
            return (verdict.uniformProfile & bit) != 0 ? new byte[0] : null;
        }
        byte[] mask = new byte[512];
        boolean any = false;
        boolean all = true;
        for (int i = 0; i < 4096; i++) {
            int profile = verdict.profiles[verdict.cells[i] & 0xFF];
            if ((profile & bit) != 0) {
                mask[i >> 3] = (byte) (mask[i >> 3] | (1 << (i & 7)));
                any = true;
            } else {
                all = false;
            }
        }
        if (!any) {
            return null;
        }
        if (all) {
            return new byte[0];
        }
        return mask;
    }

    private static int profileAt(ServerLevel level, BlockPos pos) {
        return verdict(level, pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4).profileAt(pos.getX(), pos.getY(), pos.getZ());
    }

    private static SectionVerdict verdict(ServerLevel level, int sectionX, int sectionY, int sectionZ) {
        WorldCache cache = world(level);
        if (cache.vanilla || cache.worldUniform) {
            return cache.worldUniform ? SectionVerdict.uniform(cache.worldProfile) : SectionVerdict.VANILLA;
        }
        long key = sectionKey(sectionX, sectionY, sectionZ);
        SectionVerdict verdict = cache.sections.get(key);
        if (verdict == null) {
            verdict = buildSection(cache, sectionX, sectionY, sectionZ);
            cache.sections.put(key, verdict);
        }
        return verdict;
    }

    private static WorldCache world(ServerLevel level) {
        String key = level.dimension().identifier().toString();
        WorldCache cache = WORLDS.get(key);
        if (cache != null && cache.epoch == epoch) {
            return cache;
        }
        cache = buildWorld(level, epoch);
        WORLDS.put(key, cache);
        return cache;
    }

    private static WorldCache buildWorld(ServerLevel level, int generation) {
        RegionManager manager = manager(level);
        if (manager == null || !regionsEnabled(level)) {
            return WorldCache.vanilla(generation);
        }
        ProtectedRegion global = null;
        List<ProtectedRegion> relevant = new ArrayList<>();
        for (ProtectedRegion region : manager.getRegions().values()) {
            if (ProtectedRegion.GLOBAL_REGION.equals(region.getId())) {
                global = region;
                continue;
            }
            if (BlockUpdateRules.hasTrackedValue(region)) {
                relevant.add(region);
            }
        }
        if (relevant.isEmpty() && (global == null || !BlockUpdateRules.hasTrackedValue(global))) {
            return WorldCache.vanilla(generation);
        }
        if (relevant.isEmpty()) {
            return WorldCache.uniform(generation, BlockUpdateRules.profile(List.of(), global));
        }
        return new WorldCache(generation, relevant, global);
    }

    private static SectionVerdict buildSection(WorldCache cache, int sectionX, int sectionY, int sectionZ) {
        int minX = sectionX << 4;
        int minY = sectionY << 4;
        int minZ = sectionZ << 4;
        int maxX = minX + 15;
        int maxY = minY + 15;
        int maxZ = minZ + 15;
        List<ProtectedRegion> full = new ArrayList<>();
        List<ProtectedRegion> partial = new ArrayList<>();
        for (ProtectedRegion region : cache.relevant) {
            if (!intersects(region, minX, minY, minZ, maxX, maxY, maxZ)) {
                continue;
            }
            if (containsBox(region, minX, minY, minZ, maxX, maxY, maxZ)) {
                full.add(region);
            } else {
                partial.add(region);
            }
        }
        if (partial.isEmpty() && full.isEmpty() && (cache.global == null || !BlockUpdateRules.hasTrackedValue(cache.global))) {
            return SectionVerdict.VANILLA;
        }
        if (partial.isEmpty()) {
            return SectionVerdict.uniform(BlockUpdateRules.profile(full, cache.global));
        }
        byte[] cells = new byte[4096];
        int[] profiles = new int[4];
        int profileCount = 0;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    List<ProtectedRegion> here = new ArrayList<>(full.size() + partial.size());
                    here.addAll(full);
                    int worldX = minX + x;
                    int worldY = minY + y;
                    int worldZ = minZ + z;
                    for (ProtectedRegion region : partial) {
                        if (region.contains(worldX, worldY, worldZ)) {
                            here.add(region);
                        }
                    }
                    int profile = BlockUpdateRules.profile(here, cache.global);
                    int id = -1;
                    for (int i = 0; i < profileCount; i++) {
                        if (profiles[i] == profile) {
                            id = i;
                            break;
                        }
                    }
                    if (id < 0) {
                        if (profileCount == profiles.length) {
                            profiles = Arrays.copyOf(profiles, profiles.length * 2);
                        }
                        id = profileCount;
                        profiles[profileCount++] = profile;
                    }
                    cells[(y << 8) | (z << 4) | x] = (byte) id;
                }
            }
        }
        if (profileCount == 1) {
            return SectionVerdict.uniform(profiles[0]);
        }
        return new SectionVerdict(0, Arrays.copyOf(profiles, profileCount), cells);
    }

    private static boolean intersects(ProtectedRegion region, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        BlockVector3 min = region.getMinimumPoint();
        BlockVector3 max = region.getMaximumPoint();
        return max.x() >= minX && min.x() <= maxX
                && max.y() >= minY && min.y() <= maxY
                && max.z() >= minZ && min.z() <= maxZ;
    }

    private static boolean containsBox(ProtectedRegion region, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        if (!(region instanceof ProtectedCuboidRegion)) {
            return false;
        }
        BlockVector3 min = region.getMinimumPoint();
        BlockVector3 max = region.getMaximumPoint();
        return min.x() <= minX && max.x() >= maxX
                && min.y() <= minY && max.y() >= maxY
                && min.z() <= minZ && max.z() >= maxZ;
    }

    private static long sectionKey(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | ((long) y & 0xFFFL);
    }

    @Nullable
    private static RegionManager manager(ServerLevel level) {
        try {
            if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
                return null;
            }
            World world = FabricWorlds.of(level);
            return world == null ? null : platform.getRegionContainer().get(world);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean regionsEnabled(ServerLevel level) {
        try {
            if (!(WorldGuard.getInstance().getPlatform() instanceof FabricWorldGuardPlatform platform)) {
                return false;
            }
            World world = FabricWorlds.of(level);
            if (world == null) {
                return false;
            }
            WorldConfiguration config = platform.getConfigurationManager().get(world);
            return config != null && config.useRegions;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static final class WorldCache {
        private final int epoch;
        private final boolean vanilla;
        private final boolean worldUniform;
        private final int worldProfile;
        private final List<ProtectedRegion> relevant;
        private final ProtectedRegion global;
        private final Map<Long, SectionVerdict> sections = new HashMap<>();

        private WorldCache(int epoch, boolean vanilla, boolean worldUniform, int worldProfile,
                           List<ProtectedRegion> relevant, @Nullable ProtectedRegion global) {
            this.epoch = epoch;
            this.vanilla = vanilla;
            this.worldUniform = worldUniform;
            this.worldProfile = worldProfile;
            this.relevant = relevant;
            this.global = global;
        }

        private static WorldCache vanilla(int epoch) {
            return new WorldCache(epoch, true, false, 0, List.of(), null);
        }

        private static WorldCache uniform(int epoch, int profile) {
            return new WorldCache(epoch, profile == 0, profile != 0, profile, List.of(), null);
        }

        private WorldCache(int epoch, List<ProtectedRegion> relevant, @Nullable ProtectedRegion global) {
            this(epoch, false, false, 0, relevant, global);
        }
    }

    private static final class SectionVerdict {
        private static final SectionVerdict VANILLA = uniform(0);

        private final int uniformProfile;
        private final int[] profiles;
        private final byte[] cells;

        private SectionVerdict(int uniformProfile, @Nullable int[] profiles, @Nullable byte[] cells) {
            this.uniformProfile = uniformProfile;
            this.profiles = profiles;
            this.cells = cells;
        }

        private static SectionVerdict uniform(int profile) {
            return new SectionVerdict(profile, null, null);
        }

        private int profileAt(int x, int y, int z) {
            if (cells == null) {
                return uniformProfile;
            }
            int index = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15);
            return profiles[cells[index] & 0xFF];
        }
    }
}
