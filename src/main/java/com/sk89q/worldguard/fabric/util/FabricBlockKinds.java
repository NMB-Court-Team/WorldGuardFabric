package com.sk89q.worldguard.fabric.util;

import com.sk89q.worldedit.fabric.FabricAdapter;
import com.sk89q.worldedit.world.block.BlockType;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BeaconBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DropperBlock;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * 按 WorldGuard 的分类判断方块类型的用途。
 *
 * <p>上游的 {@code Materials} 直接基于 Bukkit 的 {@code Material} 枚举做判断；
 * Fabric 侧只有 WorldEdit 的 {@link BlockType}，所以这里先转换回原版方块状态，
 * 再用原版标签与方块基类判断。只实现保护逻辑实际用到的几类，未覆盖的分类
 * 会退化成「普通方块」。</p>
 */
public final class FabricBlockKinds {

    private FabricBlockKinds() {
    }

    /**
     * 取得方块类型对应的原版默认状态。
     *
     * @param type 方块类型
     * @return 原版方块状态，转换失败时返回 {@code null}
     */
    @Nullable
    private static BlockState nativeState(BlockType type) {
        try {
            return FabricAdapter.get().toNativeBlockState(type.getDefaultState());
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 判断方块类型的注册表 id 是否等于给定 id。
     *
     * @param type 方块类型
     * @param id   注册表 id（含 {@code minecraft:} 命名空间）
     * @return id 是否相同
     */
    private static boolean is(BlockType type, String id) {
        return id.equals(type.id());
    }

    /**
     * 判断是否为液体方块（水或岩浆）。
     *
     * @param type 方块类型
     * @return 是否为液体
     */
    public static boolean isLiquid(BlockType type) {
        return is(type, "minecraft:water") || is(type, "minecraft:lava");
    }

    /**
     * 判断是否为火焰方块。
     *
     * @param type 方块类型
     * @return 是否为火焰
     */
    public static boolean isFire(BlockType type) {
        BlockState state = nativeState(type);
        return state != null && state.is(BlockTags.FIRE);
    }

    /**
     * 判断是否为岩浆方块。
     *
     * @param type 方块类型
     * @return 是否为岩浆
     */
    public static boolean isLava(BlockType type) {
        return is(type, "minecraft:lava");
    }

    /**
     * 判断踩踏或使用时是否应视为搭建行为。
     *
     * <p>例如踩踏耕地、破坏作物；这些行为在区域里按 {@code BUILD} 判定，
     * 而不是按 {@code INTERACT} 判定。</p>
     *
     * @param type 方块类型
     * @return 是否按搭建行为处理
     */
    public static boolean isConsideredBuildingIfUsed(BlockType type) {
        BlockState state = nativeState(type);
        if (state != null && state.is(BlockTags.CROPS)) {
            return true;
        }
        String id = type.id();
        return id.endsWith("_sapling")
                || id.equals("minecraft:sweet_berry_bush")
                || id.equals("minecraft:cave_vines")
                || id.equals("minecraft:cave_vines_plant")
                || id.equals("minecraft:bamboo")
                || id.equals("minecraft:cactus")
                || id.equals("minecraft:sugar_cane")
                || id.equals("minecraft:kelp")
                || id.equals("minecraft:kelp_plant")
                || id.equals("minecraft:nether_wart")
                || id.equals("minecraft:chorus_flower")
                || id.equals("minecraft:composter")
                || id.equals("minecraft:farmland");
    }

    /**
     * 判断是否为带物品栏的方块。
     *
     * @param type 方块类型
     * @return 是否为容器方块
     */
    public static boolean isInventoryBlock(BlockType type) {
        BlockState state = nativeState(type);
        if (state == null) {
            return false;
        }
        Block block = state.getBlock();
        return block instanceof ChestBlock
                || block instanceof EnderChestBlock
                || block instanceof BarrelBlock
                || block instanceof ShulkerBoxBlock
                || block instanceof AbstractFurnaceBlock
                || block instanceof HopperBlock
                || block instanceof DispenserBlock
                || block instanceof DropperBlock
                || block instanceof BrewingStandBlock
                || block instanceof EnchantingTableBlock
                || block instanceof BeaconBlock
                || block instanceof CrafterBlock;
    }

    /**
     * 判断是否为铁砧方块。
     *
     * @param type 方块类型
     * @return 是否为铁砧
     */
    public static boolean isAnvil(BlockType type) {
        BlockState state = nativeState(type);
        return state != null && state.is(BlockTags.ANVIL);
    }

    /**
     * 判断是否为床。
     *
     * @param type 方块类型
     * @return 是否为床
     */
    public static boolean isBed(BlockType type) {
        BlockState state = nativeState(type);
        return state != null && state.is(BlockTags.BEDS);
    }

    /**
     * 判断是否为告示牌类方块。
     *
     * <p>26.2 的站立、墙、悬挂与墙挂告示牌都继承 {@link SignBlock}，因此这里
     * 按基类判断即可覆盖全部材质与形态，不需要逐个枚举。</p>
     *
     * @param type 方块类型
     * @return 是否为告示牌
     */
    public static boolean isSign(BlockType type) {
        BlockState state = nativeState(type);
        return state != null && state.getBlock() instanceof SignBlock;
    }

    /**
     * 判断是否属于旧版 {@code USE} flag 覆盖的方块。
     *
     * <p>门、活板门、按钮、拉杆、栅栏门，以及大型垂滴叶和它的茎，除了
     * {@code INTERACT} 之外还要检查旧的 {@code USE} flag。</p>
     *
     * @param type 方块类型
     * @return 是否需要额外检查 {@code USE}
     */
    public static boolean isUseFlagApplicable(BlockType type) {
        String id = type.id();
        return id.endsWith("_door")
                || id.endsWith("_trapdoor")
                || id.endsWith("_button")
                || id.endsWith("_fence_gate")
                || id.equals("minecraft:lever")
                || isDripleaf(type);
    }

    /**
     * 判断是否为大型垂滴叶或其茎。
     *
     * <p>踩踏弹起和骨粉催生都看 {@code use-dripleaf}。茎被骨粉点中时同样属于这次使用。</p>
     *
     * @param type 方块类型
     * @return 是否为大型垂滴叶或茎
     */
    public static boolean isDripleaf(BlockType type) {
        String id = type.id();
        return id.equals("minecraft:big_dripleaf") || id.equals("minecraft:big_dripleaf_stem");
    }
}
