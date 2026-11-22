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

package com.sk89q.worldguard.fabric;

import com.sk89q.minecraft.util.commands.CommandException;
import com.sk89q.worldedit.extension.platform.Actor;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldguard.fabric.event.WGEventBus;
import com.sk89q.worldguard.fabric.event.block.BreakBlockEvent;
import com.sk89q.worldguard.fabric.event.block.PlaceBlockEvent;
import com.sk89q.worldguard.fabric.event.block.UseBlockEvent;
import com.sk89q.worldguard.fabric.event.entity.DamageEntityEvent;
import com.sk89q.worldguard.fabric.util.BlockRef;
import com.sk89q.worldguard.fabric.util.FabricWorlds;
import com.sk89q.worldguard.internal.platform.DebugHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 调试命令（{@code /wg debug test*}）的处理器。
 *
 * <p>与上游一样：从玩家视线方向做一次射线检测，找到最近的方块或实体，
 * 然后用该位置伪造一个事件（破坏、放置、交互、伤害）交给事件总线，
 * 最后把「是否会被拒绝」输出给执行者。上游还会生成调用栈报告并支持
 * pastebin，本移植版只输出结论，{@code stackTraceMode} 参数暂时保留未用。</p>
 */
public class FabricDebugHandler implements DebugHandler {

    /** 射线最远检查距离（格）。 */
    private static final int MAX_TRACE_DISTANCE = 20;

    /** 视线采样步长（方块）。 */
    private static final double TRACE_STEP = 0.2D;

    @Override
    public void testBreak(Actor sender, LocalPlayer target, boolean fromTarget, boolean stackTraceMode)
            throws CommandException {
        ServerPlayer player = nativePlayer(target);
        ServerPlayer source = sourceOf(sender, player, fromTarget);
        BlockPos pos = traceBlock(source);
        BlockRef block = blockRef(source, pos);

        sender.print("Testing BLOCK BREAK at " + format(pos));
        boolean allowed = !WGEventBus.fire(new BreakBlockEvent(Cause.create(player), block)).isCancelled();
        report(sender, allowed);
    }

    @Override
    public void testPlace(Actor sender, LocalPlayer target, boolean fromTarget, boolean stackTraceMode)
            throws CommandException {
        ServerPlayer player = nativePlayer(target);
        ServerPlayer source = sourceOf(sender, player, fromTarget);
        BlockPos pos = traceBlock(source);
        BlockRef block = blockRef(source, pos);

        sender.print("Testing BLOCK PLACE at " + format(pos));
        boolean allowed = !WGEventBus.fire(new PlaceBlockEvent(Cause.create(player), block)).isCancelled();
        report(sender, allowed);
    }

    @Override
    public void testInteract(Actor sender, LocalPlayer target, boolean fromTarget, boolean stackTraceMode)
            throws CommandException {
        ServerPlayer player = nativePlayer(target);
        ServerPlayer source = sourceOf(sender, player, fromTarget);
        BlockPos pos = traceBlock(source);
        BlockRef block = blockRef(source, pos);

        sender.print("Testing BLOCK INTERACT at " + format(pos));
        boolean allowed = !WGEventBus.fire(new UseBlockEvent(Cause.create(player), block)).isCancelled();
        report(sender, allowed);
    }

    @Override
    public void testDamage(Actor sender, LocalPlayer target, boolean fromTarget, boolean stackTraceMode)
            throws CommandException {
        ServerPlayer player = nativePlayer(target);
        ServerPlayer source = sourceOf(sender, player, fromTarget);
        Entity entity = traceEntity(source);

        sender.print("Testing ENTITY DAMAGE at " + entity.getType().toShortString() + " " + format(entity.blockPosition()));
        boolean allowed = !WGEventBus.fire(new DamageEntityEvent(Cause.create(player), entity)).isCancelled();
        report(sender, allowed);
    }

    private static void report(Actor sender, boolean allowed) {
        sender.print(allowed ? "Result: allowed (no listener denied it)." : "Result: denied by a listener.");
    }

    private static String format(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    private static ServerPlayer nativePlayer(LocalPlayer player) throws CommandException {
        if (!(player instanceof FabricPlayer fabricPlayer)) {
            throw new CommandException("The debug target must be an online player.");
        }
        return fabricPlayer.getPlayer();
    }

    private static ServerPlayer sourceOf(Actor sender, ServerPlayer target, boolean fromTarget)
            throws CommandException {
        if (fromTarget) {
            return target;
        }
        if (sender instanceof FabricPlayer fabricPlayer) {
            return fabricPlayer.getPlayer();
        }
        throw new CommandException("If this command is not to be used in-game, use -t to run the test "
                + "from the viewpoint of the given player rather than yourself.");
    }

    /**
     * 沿视线找出第一个非空气方块。
     *
     * @param player 视线来源
     * @return 命中的方块坐标
     * @throws CommandException 视线内没有合适方块时抛出
     */
    private static BlockPos traceBlock(ServerPlayer player) throws CommandException {
        BlockPos found = tracePositions(player);
        if (found == null) {
            throw new CommandException("Not currently looking at a block that is close enough.");
        }
        return found;
    }

    /**
     * 沿视线找出第一个实体（不含视线来源玩家自己）。
     *
     * @param player 视线来源
     * @return 命中的实体
     * @throws CommandException 视线内没有合适实体时抛出
     */
    private static Entity traceEntity(ServerPlayer player) throws CommandException {
        ServerLevel level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        BlockPos last = null;

        for (int step = 1; step <= (int) (MAX_TRACE_DISTANCE / TRACE_STEP); step++) {
            Vec3 point = eye.add(look.scale(step * TRACE_STEP));
            BlockPos pos = BlockPos.containing(point);
            if (pos.equals(last)) {
                continue;
            }
            last = pos;

            List<Entity> entities = level.getEntities(player, new AABB(pos).inflate(1.0D),
                    entity -> !entity.isSpectator() && entity.isAlive());
            if (!entities.isEmpty()) {
                return entities.get(0);
            }
        }

        throw new CommandException("Not currently looking at an entity that is close enough.");
    }

    /**
     * 沿视线找出第一个非空气方块。
     *
     * @param player 视线来源
     * @return 命中的方块坐标，没找到时返回 {@code null}
     */
    private static BlockPos tracePositions(ServerPlayer player) {
        ServerLevel level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        BlockPos last = null;

        for (int step = 1; step <= (int) (MAX_TRACE_DISTANCE / TRACE_STEP); step++) {
            Vec3 point = eye.add(look.scale(step * TRACE_STEP));
            BlockPos pos = BlockPos.containing(point);
            if (pos.equals(last)) {
                continue;
            }
            last = pos;

            BlockState state = level.getBlockState(pos);
            if (!state.isAir()) {
                return pos;
            }
        }

        return null;
    }

    /**
     * 由原版方块构造事件用的方块引用。
     *
     * @param player 所在玩家
     * @param pos 方块坐标
     * @return 方块引用
     */
    private static BlockRef blockRef(ServerPlayer player, BlockPos pos) {
        BlockState state = player.level().getBlockState(pos);
        return new BlockRef(
                FabricWorlds.of(player.level()),
                BlockVector3.at(pos.getX(), pos.getY(), pos.getZ()),
                com.sk89q.worldedit.fabric.FabricAdapter.get().fromNativeBlockState(state).getBlockType());
    }
}
