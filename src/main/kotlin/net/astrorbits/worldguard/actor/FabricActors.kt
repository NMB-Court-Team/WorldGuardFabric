package net.astrorbits.worldguard.actor

import com.sk89q.worldedit.extension.platform.Actor
import com.sk89q.worldedit.fabric.FabricAdapter
import com.sk89q.worldguard.fabric.FabricPlayer
import net.minecraft.commands.CommandSourceStack
import net.minecraft.server.level.ServerPlayer

/**
 * 把命令来源转换成 WorldGuard 的 Actor。
 *
 * 玩家来源包装成 [FabricPlayer]（带区域/会话语义），控制台、命令方块与其它假源
 * 直接复用 FAWE 的 `CoreMcCommandSender`（权限恒真，与上游行为一致）。
 */
object FabricActors {

    /**
     * 从 Brigadier 的命令来源构造 Actor。
     */
    fun fromSource(source: CommandSourceStack): Actor {
        val player = source.player
        if (player != null) {
            return fromPlayer(player)
        }
        return FabricAdapter.get().adaptCommandSource(source)
    }

    /**
     * 把服务端玩家包装成 Actor。
     */
    fun fromPlayer(player: ServerPlayer): Actor = FabricPlayer.wrap(player)
}
