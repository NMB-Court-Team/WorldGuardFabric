package net.astrorbits.worldguard.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.sk89q.worldguard.fabric.FabricDamagePolicy;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 按世界配置关掉玩家死亡消息。
 *
 * <p>{@code die} 用游戏规则 {@code showDeathMessages} 决定是否广播死亡文字，
 * 以及发给死者本人的战斗击杀包是否带文字。
 * {@code player-damage.disable-death-messages} 为 true 时把这次读取结果改成
 * 关闭，死亡、掉落和计分仍按原版继续。</p>
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerDeathMixin {

    /**
     * 配置要求不发送死亡消息时，让这次死亡走游戏规则关闭时的分支。
     *
     * @param showDeathMessage 游戏规则 {@code showDeathMessages} 的当前值
     * @return 传给后续分支的值
     */
    @ModifyExpressionValue(
            method = "die",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;",
                    ordinal = 0
            )
    )
    private Object wgf$suppressDeathMessages(Object showDeathMessage) {
        if (Boolean.TRUE.equals(showDeathMessage)
                && FabricDamagePolicy.suppressDeathMessages((ServerPlayer) (Object) this)) {
            return Boolean.FALSE;
        }
        return showDeathMessage;
    }
}
