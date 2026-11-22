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

package com.sk89q.worldguard.fabric.util;

import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.item.ItemType;
import com.sk89q.worldguard.blacklist.target.BlockTarget;
import com.sk89q.worldguard.blacklist.target.ItemTarget;
import com.sk89q.worldguard.blacklist.target.Target;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * 把原版方块、物品转换成黑名单使用的 {@link Target}。
 *
 * <p>上游通过 Bukkit 的 {@code Material} 判断「是方块还是物品」，这里改用
 * {@link BlockItem} 判断：方块物品按方块注册表匹配，其余按物品注册表匹配，
 * 这样 {@code blacklist.txt} 里写 {@code minecraft:stone} 或
 * {@code minecraft:iron_sword} 都能命中。</p>
 */
public final class FabricTargets {

    private FabricTargets() {
    }

    /**
     * 以方块类型构造目标。
     *
     * @param type 方块类型
     * @return 黑名单目标
     */
    public static Target of(BlockType type) {
        return new BlockTarget(type);
    }

    /**
     * 以物品类型构造目标。
     *
     * @param type 物品类型
     * @return 黑名单目标
     */
    public static Target of(ItemType type) {
        return new ItemTarget(type);
    }

    /**
     * 以物品栈构造目标，方块物品按方块处理。
     *
     * @param stack 物品栈
     * @return 黑名单目标；空栈或注册表里找不到物品时返回 {@code null}
     */
    @Nullable
    public static Target of(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }

        Item item = stack.getItem();
        Identifier key = BuiltInRegistries.ITEM.getKey(item);
        if (key == null) {
            return null;
        }

        return of(key.toString(), item instanceof BlockItem);
    }

    /**
     * 按注册表 id 构造目标。
     *
     * @param id 注册表 id
     * @param block 是否优先按方块处理；为 {@code true} 但方块注册表里没有该 id 时，
     *              回退到物品注册表
     * @return 黑名单目标；{@code block} 为 {@code true} 时先查方块注册表、查不到再查
     *         物品注册表，为 {@code false} 时只查物品注册表，都查不到返回 {@code null}
     */
    @Nullable
    public static Target of(String id, boolean block) {
        if (block) {
            BlockType blockType = com.sk89q.worldedit.world.block.BlockTypes.get(id);
            if (blockType != null) {
                return new BlockTarget(blockType);
            }
        }

        ItemType itemType = com.sk89q.worldedit.world.item.ItemTypes.get(id);
        return itemType == null ? null : new ItemTarget(itemType);
    }

    /**
     * 取得与某个实体类型对应的物品目标，用于「生成/销毁实体」类黑名单规则。
     *
     * <p>例如掉落的物品、船、矿车这些实体，其 id 与物品 id 一致，可以直接匹配；
     * 没有同名物品的实体（例如苦力怕）返回 {@code null}，由调用方跳过。</p>
     *
     * @param entityTypeId 实体类型 id
     * @return 黑名单目标，没有同名物品时返回 {@code null}
     */
    @Nullable
    public static Target relatedItem(String entityTypeId) {
        ItemType itemType = com.sk89q.worldedit.world.item.ItemTypes.get(entityTypeId);
        return itemType == null ? null : new ItemTarget(itemType);
    }
}
