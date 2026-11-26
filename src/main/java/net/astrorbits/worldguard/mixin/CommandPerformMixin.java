package net.astrorbits.worldguard.mixin;

import com.mojang.brigadier.ParseResults;
import com.sk89q.worldguard.fabric.FabricChatPolicy;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 玩家命令执行前检查 {@code allowed-cmds} 与 {@code blocked-cmds}。
 *
 * <p>来源不是玩家时直接放行，控制台和没有玩家来源的命令方块不受这两份名单影响。
 * 来源是玩家时，按该玩家脚下的区域决定这次命令是否执行。</p>
 */
@Mixin(Commands.class)
public class CommandPerformMixin {

    /**
     * 名单拒绝这次命令时取消执行。
     *
     * @param command 解析结果，从中取出执行者
     * @param commandString 去掉前导斜杠后的命令文本
     * @param ci 回调信息
     */
    @Inject(method = "performCommand", at = @At("HEAD"), cancellable = true)
    private void wgf$filterCommand(ParseResults<CommandSourceStack> command, String commandString, CallbackInfo ci) {
        ServerPlayer player = command.getContext().getSource().getPlayer();
        if (player != null && !FabricChatPolicy.allowCommand(player, commandString)) {
            ci.cancel();
        }
    }
}
