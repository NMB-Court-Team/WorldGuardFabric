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
import java.util.WeakHashMap;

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
    /**
     * 按世界实例缓存。
     *
     * <p>不能用维度 id 当键：同一维度 id 在不同存档里是两份不同的区域数据，换存档后会读到上一份缓存。
     * 用世界实例当键既避免这个问题，也省掉了每次查询都要拼一次维度 id 字符串。</p>
     */
    private static final Map<ServerLevel, WorldCache> WORLDS = new WeakHashMap<>();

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
        return verdict.blockUpdateMask(BlockUpdateRules.bit(Flags.BLOCK_UPDATE));
    }

    /**
     * 这个世界有没有任何区域写过参与继承的开关。
     *
     * <p>没有时每一段的结论都与原版相同，整份冻结掩码必定为空。发送端据此跳过整轮段遍历。
     * 区域改动会让代数加一，下一次调用重新判定。</p>
     *
     * @param level 世界
     * @return 需要逐段检查时返回 {@code true}
     */
    public static boolean tracksAnyBlockUpdate(ServerLevel level) {
        return !world(level).vanilla;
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
        WorldCache cache = WORLDS.get(level);
        if (cache != null && cache.epoch == epoch) {
            return cache;
        }
        cache = buildWorld(level, epoch);
        WORLDS.put(level, cache);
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
        // 一格的结论只取决于"这一格落在哪几个 partial 区域里"，与 full、global 无关。
        // partial 通常只有几个，把命中集合编码成一个 long 位掩码后按掩码缓存剖面，
        // 一个段最多按"实际出现的命中组合"算几次，而不是对 4096 格各算一次。
        boolean cacheBySubset = partial.size() <= Long.SIZE;
        Map<Long, Integer> subsetProfiles = cacheBySubset ? new HashMap<>() : null;
        List<ProtectedRegion> here = new ArrayList<>(full.size() + Math.min(partial.size(), 16));
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    int worldX = minX + x;
                    int worldY = minY + y;
                    int worldZ = minZ + z;
                    int profile;
                    if (cacheBySubset) {
                        long subset = 0L;
                        for (int i = 0; i < partial.size(); i++) {
                            if (partial.get(i).contains(worldX, worldY, worldZ)) {
                                subset |= 1L << i;
                            }
                        }
                        Integer cached = subsetProfiles.get(subset);
                        if (cached != null) {
                            profile = cached;
                        } else {
                            here.clear();
                            here.addAll(full);
                            for (int i = 0; i < partial.size(); i++) {
                                if ((subset & (1L << i)) != 0) {
                                    here.add(partial.get(i));
                                }
                            }
                            profile = BlockUpdateRules.profile(here, cache.global);
                            subsetProfiles.put(subset, profile);
                        }
                    } else {
                        here.clear();
                        here.addAll(full);
                        for (ProtectedRegion region : partial) {
                            if (region.contains(worldX, worldY, worldZ)) {
                                here.add(region);
                            }
                        }
                        profile = BlockUpdateRules.profile(here, cache.global);
                    }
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

        /** 整段都冻结时共用的空位图；长度 0 在协议里就表示"整段冻结"。 */
        private static final byte[] ALL_FROZEN = new byte[0];

        private final int uniformProfile;
        private final int[] profiles;
        private final byte[] cells;

        /** 位图只算一次：发送端每次补发整份附近掩码都会问同一批段。 */
        private byte[] mask;
        private int maskBit = -1;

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

        /**
         * 这一位对应的冻结位图。
         *
         * @param bit {@link BlockUpdateRules#bit} 给出的拒绝位
         * @return {@code null} 表示整段允许；长度 0 表示整段冻结；否则是 512 字节位图
         */
        @Nullable
        private byte[] blockUpdateMask(int bit) {
            if (cells == null) {
                return (uniformProfile & bit) != 0 ? ALL_FROZEN : null;
            }
            if (maskBit != bit) {
                mask = computeMask(bit);
                maskBit = bit;
            }
            return mask;
        }

        @Nullable
        private byte[] computeMask(int bit) {
            byte[] result = null;
            boolean all = true;
            for (int i = 0; i < 4096; i++) {
                if ((profiles[cells[i] & 0xFF] & bit) != 0) {
                    if (result == null) {
                        result = new byte[512];
                    }
                    result[i >> 3] = (byte) (result[i >> 3] | (1 << (i & 7)));
                } else {
                    all = false;
                }
            }
            if (result == null) {
                return null;
            }
            return all ? ALL_FROZEN : result;
        }
    }
}
