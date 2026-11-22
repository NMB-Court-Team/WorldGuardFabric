package com.sk89q.worldguard.fabric.event.player;

import com.sk89q.worldguard.fabric.event.WGEvent;
import net.minecraft.server.level.ServerPlayer;

import java.util.Objects;

/**
 * 需要重新处理一个玩家的状态时触发。
 *
 * <p>对应上游在玩家进服、世界切换与 WorldGuard 重新加载后复位会话的入口。目前还没有
 * 生产者：会话标志的处理随之后的阶段接入，届时由玩家进入世界与重载路径构造该事件。</p>
 */
public class ProcessPlayerEvent extends WGEvent {

    private final ServerPlayer player;

    /**
     * 创建事件。
     *
     * @param player 需要处理的玩家
     */
    public ProcessPlayerEvent(ServerPlayer player) {
        this.player = Objects.requireNonNull(player, "player");
    }

    /**
     * 取得玩家。
     *
     * @return 玩家
     */
    public ServerPlayer getPlayer() {
        return player;
    }

}
