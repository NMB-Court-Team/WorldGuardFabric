package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sk89q.worldguard.fabric.FabricChatPolicy;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.OutgoingChatMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 按收件人脚下的 {@code receive-chat} 决定这条玩家聊天要不要发给他。
 *
 * <p>发送者能不能发言，以及过滤后一个收件人都没有时要不要整条取消，
 * 在 {@code ServerMessageEvents.ALLOW_CHAT_MESSAGE} 里决定。这里只跳过单个收件人。
 * 死亡、进服这类系统消息不经过这个方法。</p>
 */
@Mixin(PlayerList.class)
public class PlayerListChatMixin {

    /**
     * 收件人被拒绝时不把这条聊天发给他。
     *
     * @param player 收件人
     * @param message 即将下发的聊天
     * @param filtered 原版聊天过滤是否对这个收件人生效
     * @param chatType 聊天类型
     * @param original 原始下发
     */
    @WrapOperation(method = "broadcastChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Ljava/util/function/Predicate;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/chat/ChatType$Bound;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;sendChatMessage(Lnet/minecraft/network/chat/OutgoingChatMessage;ZLnet/minecraft/network/chat/ChatType$Bound;)V"))
    private void wgf$filterRecipient(ServerPlayer player, OutgoingChatMessage message, boolean filtered,
                                     ChatType.Bound chatType, Operation<Void> original) {
        if (FabricChatPolicy.allowReceive(player)) {
            original.call(player, message, filtered, chatType);
        }
    }
}
