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

import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.entity.EntityType;
import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldguard.fabric.event.DelegateEvents;
import com.sk89q.worldguard.fabric.event.WGEventBus;
import com.sk89q.worldguard.fabric.event.block.BreakBlockEvent;
import com.sk89q.worldguard.fabric.event.block.PlaceBlockEvent;
import com.sk89q.worldguard.fabric.event.block.UseBlockEvent;
import com.sk89q.worldguard.fabric.event.entity.DamageEntityEvent;
import com.sk89q.worldguard.fabric.event.entity.DestroyEntityEvent;
import com.sk89q.worldguard.fabric.event.entity.SpawnEntityEvent;
import com.sk89q.worldguard.fabric.event.entity.UseEntityEvent;
import com.sk89q.worldguard.fabric.util.BlockRef;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * 供其它模块（箱子保护、黑名单、其它插件）主动询问「这个动作会不会被拦」的
 * 查询入口。
 *
 * <p>本类对应上游的 {@code ProtectionQuery}：它把一次询问包装成静默的抽象
 * 事件并当场触发，因此会完整走一遍 {@link com.sk89q.worldguard.fabric.listener.RegionProtectionListener}
 * 与 {@link com.sk89q.worldguard.fabric.listener.BuildPermissionListener}
 * 的判定。每个动作都有对应的事件类型，调用方按动作选择方法即可。</p>
 */
@SuppressWarnings("unused")
public class ProtectionQuery {

    /**
     * 测试放置方块。
     *
     * @param cause    触发原因（可以是玩家、实体或任意对象）
     * @param location 放置位置
     * @param type     方块类型
     * @return 是否被拒绝
     */
    public boolean testBlockPlace(@Nullable Object cause, Location location, BlockType type) {
        return fireSilently(new PlaceBlockEvent(Cause.create(cause), location, type));
    }

    /**
     * 测试破坏方块。
     *
     * @param cause 触发原因
     * @param block 方块
     * @return 是否被拒绝
     */
    public boolean testBlockBreak(@Nullable Object cause, BlockRef block) {
        return fireSilently(new BreakBlockEvent(Cause.create(cause), block));
    }

    /**
     * 测试使用方块。
     *
     * @param cause 触发原因
     * @param block 方块
     * @return 是否被拒绝
     */
    public boolean testBlockInteract(@Nullable Object cause, BlockRef block) {
        return fireSilently(new UseBlockEvent(Cause.create(cause), block));
    }

    /**
     * 测试生成实体。
     *
     * @param cause    触发原因
     * @param location 生成位置
     * @param type     实体类型
     * @return 是否被拒绝
     */
    public boolean testEntityPlace(@Nullable Object cause, Location location, EntityType type) {
        return fireSilently(new SpawnEntityEvent(Cause.create(cause), location, type));
    }

    /**
     * 测试移除实体。
     *
     * @param cause  触发原因
     * @param entity 实体
     * @return 是否被拒绝
     */
    public boolean testEntityDestroy(@Nullable Object cause, Entity entity) {
        return fireSilently(new DestroyEntityEvent(Cause.create(cause), entity));
    }

    /**
     * 测试与实体交互。
     *
     * @param cause  触发原因
     * @param entity 实体
     * @return 是否被拒绝
     */
    public boolean testEntityInteract(@Nullable Object cause, Entity entity) {
        return fireSilently(new UseEntityEvent(Cause.create(cause), entity));
    }

    /**
     * 测试伤害实体。
     *
     * @param cause  触发原因
     * @param entity 实体
     * @return 是否被拒绝
     */
    public boolean testEntityDamage(@Nullable Object cause, Entity entity) {
        return fireSilently(new DamageEntityEvent(Cause.create(cause), entity));
    }

    /**
     * 把事件设为静默后触发，并返回是否被取消。
     *
     * @param event 事件
     * @return 是否被取消
     */
    private static boolean fireSilently(com.sk89q.worldguard.fabric.event.DelegateEvent event) {
        DelegateEvents.setSilent(event);
        return WGEventBus.fire(event).isCancelled();
    }
}
