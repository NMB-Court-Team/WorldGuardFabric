package net.astrorbits.worldguard.dynamics;

import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BuddingAmethystBlock;
import net.minecraft.world.level.block.ChangeOverTimeBlock;
import net.minecraft.world.level.block.CoralBlock;
import net.minecraft.world.level.block.CoralFanBlock;
import net.minecraft.world.level.block.CoralWallFanBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.FrostedIceBlock;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.MushroomBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.SpreadingSnowyBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * 随机刻和哪一个叶子开关对应。
 *
 * <p>能对应到一个叶子时，整次随机刻只在该叶子有效拒绝时取消。
 * 耕地同时对应 {@code soil-dry} 和 {@code moisture-change}，两个都拒绝才取消整次随机刻，
 * 只拒绝其中一个时仍进入方块，由各自的判定关掉那一半。
 * 火和霜冰的随机刻还包含老化，不在这里整次取消。
 * 对不上叶子的方块和流体只看 {@code random-ticks}。岩浆随机刻看 {@code lava-fire}。</p>
 */
public final class RandomTickLeaves {

    private RandomTickLeaves() {
    }

    /**
     * 这次方块随机刻是否应取消。
     *
     * @param level 世界
     * @param pos 方块坐标
     * @param state 将要随机刻的方块
     * @return 需要跳过这次随机刻时返回 {@code true}
     */
    public static boolean cancelBlock(Level level, BlockPos pos, BlockState state) {
        if (state == null || state.getBlock() instanceof FireBlock || state.getBlock() instanceof FrostedIceBlock) {
            return false;
        }
        if (state.getBlock() instanceof FarmlandBlock) {
            return SectionUpdateCache.denies(level, pos, Flags.SOIL_DRY)
                    && SectionUpdateCache.denies(level, pos, Flags.MOISTURE_CHANGE);
        }
        StateFlag leaf = leaf(state);
        if (leaf != null) {
            return SectionUpdateCache.denies(level, pos, leaf);
        }
        return SectionUpdateCache.denies(level, pos, Flags.RANDOM_TICKS);
    }

    /**
     * 这次流体随机刻是否应取消。
     *
     * @param level 世界
     * @param pos 流体坐标
     * @param fluid 将要随机刻的流体
     * @return 需要跳过这次随机刻时返回 {@code true}
     */
    public static boolean cancelFluid(Level level, BlockPos pos, FluidState fluid) {
        if (fluid != null && fluid.is(Fluids.LAVA)) {
            return SectionUpdateCache.denies(level, pos, Flags.LAVA_FIRE);
        }
        return SectionUpdateCache.denies(level, pos, Flags.RANDOM_TICKS);
    }

    private static StateFlag leaf(BlockState state) {
        if (state.getBlock() instanceof CropBlock
                || state.getBlock() instanceof PitcherCropBlock
                || state.getBlock() instanceof StemBlock) {
            return Flags.CROP_GROWTH;
        }
        if (state.getBlock() instanceof LeavesBlock) {
            return Flags.LEAF_DECAY;
        }
        if (state.getBlock() instanceof SpreadingSnowyBlock) {
            return state.is(net.minecraft.world.level.block.Blocks.MYCELIUM) ? Flags.MYCELIUM_SPREAD : Flags.GRASS_SPREAD;
        }
        if (state.getBlock() instanceof VineBlock) {
            return Flags.VINE_GROWTH;
        }
        if (state.getBlock() instanceof MushroomBlock) {
            return Flags.MUSHROOMS;
        }
        if (state.getBlock() instanceof BuddingAmethystBlock) {
            return Flags.ROCK_GROWTH;
        }
        if (state.getBlock() instanceof CoralBlock
                || state.getBlock() instanceof CoralFanBlock
                || state.getBlock() instanceof CoralWallFanBlock) {
            return Flags.CORAL_FADE;
        }
        if (state.getBlock() instanceof ChangeOverTimeBlock) {
            return Flags.COPPER_FADE;
        }
        if (state.getBlock() instanceof IceBlock) {
            return Flags.ICE_MELT;
        }
        if (state.getBlock() instanceof SnowLayerBlock) {
            return Flags.SNOW_MELT;
        }
        return null;
    }
}
