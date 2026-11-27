package net.astrorbits.worldguard.mixin;

import com.mojang.brigadier.ParseResults;
import com.sk89q.worldguard.fabric.FabricChatPolicy;
import com.sk89q.worldguard.fabric.FabricSecurity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 玩家命令执行前检查游戏内 {@code /op}，以及 {@code allowed-cmds} 与 {@code blocked-cmds}。
 *
 * <p>{@code security.block-in-game-op-command} 为 {@code true} 时，玩家执行的 {@code /op} 或 {@code /minecraft:op}
 * （忽略大小写）在这里取消。权限等级和 OP 名单不变，这次命令不再交给区域名单。
 * 来源不是玩家时，{@code /op} 和区域命令名单都直接放行。
 * 安全键没有取消时，来源是玩家的命令再按脚下区域的名单决定是否执行。</p>
 */
@Mixin(Commands.class)
public class CommandPerformMixin {

    /**
     * 游戏内 {@code /op} 或 {@code /minecraft:op} 被安全键拒绝，或区域名单拒绝这次命令时，取消执行。
     * 安全键已经取消时，不再查询区域名单。
     *
     * @param command 解析结果，从中取出执行者
     * @param commandString 去掉前导斜杠后的命令文本
     * @param ci 回调信息
     */
    @Inject(method = "performCommand", at = @At("HEAD"), cancellable = true)
    private void wgf$filterCommand(ParseResults<CommandSourceStack> command, String commandString, CallbackInfo ci) {
        CommandSourceStack source = command.getContext().getSource();
        if (FabricSecurity.denyInGameOp(source, commandString)) {
            ci.cancel();
            return;
        }
        ServerPlayer player = source.getPlayer();
        if (player != null && !FabricChatPolicy.allowCommand(player, commandString)) {
            ci.cancel();
        }
    }
}
