package net.astrorbits.worldguard.dynamics;

import com.google.common.collect.Iterables;
import com.sk89q.worldguard.protection.FlagValueCalculator;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.util.NormativeOrders;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 把区域上写明的方块动态开关折成一份有效值。
 *
 * <p>每个开关先按区域优先级和父区域继承取出明确胜出值。没人写过时保留空值，
 * 不把默认允许填回去。空值再跟随上一级：{@code random-ticks} 与 {@code block-gravity}
 * 跟随 {@code block-update}；直接叶子跟随 {@code block-update}；随机刻叶子跟随 {@code random-ticks}。
 * {@code block-update} 自己没人写时是允许。{@code lightning} 不在这套继承里。</p>
 *
 * <p>{@code ice-form} 和 {@code snow-fall} 的上一级仍是 {@code block-update}。
 * 自身有明确值时用自身。自身没写、{@code block-update} 的有效值不是拒绝，
 * 而 {@code random-ticks} 的有效值是拒绝时，结冰或落雪也拒绝。
 * 只把 {@code random-ticks} 写成允许，不会在 {@code block-update} 拒绝时重新结冰或落雪。</p>
 */
public final class BlockUpdateRules {

    /**
     * 参与继承的开关，下标与 {@link #profile} 的位一致。
     * 位为 1 表示该开关的有效值是拒绝。
     */
    private static final StateFlag[] TRACKED = {
            Flags.BLOCK_UPDATE,
            Flags.RANDOM_TICKS,
            Flags.BLOCK_GRAVITY,
            Flags.PISTONS,
            Flags.WATER_FLOW,
            Flags.LAVA_FLOW,
            Flags.LAVA_HARDEN,
            Flags.SNOW_FALL,
            Flags.ICE_FORM,
            Flags.FROSTED_ICE_FORM,
            Flags.CROP_GROWTH,
            Flags.LEAF_DECAY,
            Flags.GRASS_SPREAD,
            Flags.VINE_GROWTH,
            Flags.MUSHROOMS,
            Flags.MYCELIUM_SPREAD,
            Flags.ROCK_GROWTH,
            Flags.SCULK_GROWTH,
            Flags.CORAL_FADE,
            Flags.COPPER_FADE,
            Flags.SOIL_DRY,
            Flags.MOISTURE_CHANGE,
            Flags.FIRE_SPREAD,
            Flags.LAVA_FIRE,
            Flags.ICE_MELT,
            Flags.SNOW_MELT,
            Flags.FROSTED_ICE_MELT
    };

    private static final int BLOCK_UPDATE = 0;
    private static final int RANDOM_TICKS = 1;
    private static final int BLOCK_GRAVITY = 2;
    private static final int ICE_FORM = 8;
    private static final int SNOW_FALL = 7;

    /** 直接跟随 {@code block-update} 的叶子，不含结冰和落雪。 */
    private static final int[] DIRECT_LEAVES = {3, 4, 5, 6, 9};

    /** 跟随 {@code random-ticks} 的叶子。 */
    private static final int[] RANDOM_LEAVES = {10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26};

    private BlockUpdateRules() {
    }

    /**
     * 这个开关是否参与三层继承。
     *
     * @param flag 要查的开关
     * @return 在 {@link #TRACKED} 里时返回 {@code true}
     */
    public static boolean tracks(StateFlag flag) {
        return index(flag) >= 0;
    }

    /**
     * 拒绝位。未知开关返回 0，调用方不会因此拒绝。
     *
     * @param flag 要查的开关
     * @return 该开关在剖面里的位；不参与继承时返回 0
     */
    public static int bit(StateFlag flag) {
        int index = index(flag);
        return index < 0 ? 0 : 1 << index;
    }

    /**
     * 区域自身或父区域是否写过任何一个参与继承的开关。
     *
     * @param region 区域，含 {@code __global__}
     * @return 至少有一个明确值时返回 {@code true}
     */
    public static boolean hasTrackedValue(ProtectedRegion region) {
        for (StateFlag flag : TRACKED) {
            if (FlagValueCalculator.getEffectiveFlagOf(region, flag, null) != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * 计算这组区域的有效拒绝位。
     *
     * <p>调用方不要把 {@code __global__} 放进 {@code regions}；它单独传入，并保持最低优先级。
     * 同一优先级上拒绝压过允许。主线程调用，列表会被复制后再排序。</p>
     *
     * @param regions 几何上命中的普通区域，可以是空列表
     * @param global 该世界的全局区域；没有时传 {@code null}
     * @return 拒绝位集合。0 表示全部允许
     */
    public static int profile(List<ProtectedRegion> regions, @Nullable ProtectedRegion global) {
        List<ProtectedRegion> sorted = new ArrayList<>(regions);
        NormativeOrders.sort(sorted);
        StateFlag.State[] explicit = new StateFlag.State[TRACKED.length];
        for (int i = 0; i < TRACKED.length; i++) {
            explicit[i] = explicit(sorted, global, TRACKED[i]);
        }
        StateFlag.State blockUpdate = explicit[BLOCK_UPDATE] != null ? explicit[BLOCK_UPDATE] : StateFlag.State.ALLOW;
        StateFlag.State randomTicks = explicit[RANDOM_TICKS] != null ? explicit[RANDOM_TICKS] : blockUpdate;
        int bits = 0;
        bits = put(bits, BLOCK_UPDATE, blockUpdate);
        bits = put(bits, RANDOM_TICKS, randomTicks);
        StateFlag.State gravity = explicit[BLOCK_GRAVITY] != null ? explicit[BLOCK_GRAVITY] : blockUpdate;
        bits = put(bits, BLOCK_GRAVITY, gravity);
        for (int leaf : DIRECT_LEAVES) {
            StateFlag.State value = explicit[leaf] != null ? explicit[leaf] : blockUpdate;
            bits = put(bits, leaf, value);
        }
        bits = put(bits, ICE_FORM, precipitation(explicit[ICE_FORM], blockUpdate, randomTicks));
        bits = put(bits, SNOW_FALL, precipitation(explicit[SNOW_FALL], blockUpdate, randomTicks));
        for (int leaf : RANDOM_LEAVES) {
            StateFlag.State value = explicit[leaf] != null ? explicit[leaf] : randomTicks;
            bits = put(bits, leaf, value);
        }
        return bits;
    }

    /**
     * 活塞底座或活塞头。
     *
     * @param block 方块
     * @return 是活塞时返回 {@code true}
     */
    public static boolean isPiston(Block block) {
        return block instanceof PistonBaseBlock || block instanceof PistonHeadBlock;
    }

    /**
     * 活塞底座或活塞头。
     *
     * @param state 方块状态
     * @return 是活塞时返回 {@code true}
     */
    public static boolean isPiston(BlockState state) {
        return state != null && isPiston(state.getBlock());
    }

    /**
     * 结冰或落雪的有效值。
     *
     * <p>自身有明确值时用自身。否则用 {@code block-update}。
     * 自身没写、{@code block-update} 也没拒绝，而 {@code random-ticks} 拒绝时，结果是拒绝。</p>
     */
    private static StateFlag.State precipitation(@Nullable StateFlag.State explicit, StateFlag.State blockUpdate,
                                                 StateFlag.State randomTicks) {
        if (explicit != null) {
            return explicit;
        }
        if (blockUpdate != StateFlag.State.DENY && randomTicks == StateFlag.State.DENY) {
            return StateFlag.State.DENY;
        }
        return blockUpdate;
    }

    private static int put(int bits, int index, StateFlag.State state) {
        if (state == StateFlag.State.DENY) {
            return bits | (1 << index);
        }
        return bits;
    }

    @Nullable
    private static StateFlag.State explicit(List<ProtectedRegion> sorted, @Nullable ProtectedRegion global, StateFlag flag) {
        int minimumPriority = Integer.MIN_VALUE;
        List<StateFlag.State> values = new ArrayList<>();
        Set<ProtectedRegion> ignoredParents = new HashSet<>();
        Iterable<ProtectedRegion> applicable = global == null
                ? sorted
                : Iterables.concat(sorted, Collections.singletonList(global));
        for (ProtectedRegion region : applicable) {
            int priority = FlagValueCalculator.getPriorityOf(region);
            if (priority < minimumPriority) {
                break;
            }
            if (!ignoredParents.contains(region)) {
                StateFlag.State value = FlagValueCalculator.getEffectiveFlagOf(region, flag, null);
                if (value != null) {
                    minimumPriority = priority;
                    values.add(value);
                }
                ProtectedRegion parent = region.getParent();
                while (parent != null) {
                    ignoredParents.add(parent);
                    parent = parent.getParent();
                }
            }
        }
        if (values.isEmpty()) {
            return null;
        }
        return StateFlag.combine(values);
    }

    private static int index(StateFlag flag) {
        for (int i = 0; i < TRACKED.length; i++) {
            if (TRACKED[i] == flag) {
                return i;
            }
        }
        return -1;
    }
}
