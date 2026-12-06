package net.astrorbits.worldguard.mixin;

import net.astrorbits.worldguard.event.FabricEventRegistrar;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 手持刷怪蛋生成生物之前派发生成事件。
 *
 * <p>点方块和点水面两条使用路径都经过 {@code spawnMob}。监听器拒绝时返回
 * {@link InteractionResult#FAIL}，生物不会被创建，刷怪蛋也不会被消耗。
 * 发射器和对成年动物使用刷怪蛋不经过这里。</p>
 */
@Mixin(SpawnEggItem.class)
public abstract class SpawnEggItemMixin {

    /**
     * 在创建生物之前取消被拒绝的使用。
     *
     * @param type 即将生成的实体类型
     * @param user 使用者，可能为 {@code null}
     * @param itemStack 刷怪蛋物品栈
     * @param level 服务端世界
     * @param spawnPos 生物出现的方块
     * @param tryMoveDown 是否向下寻找落点
     * @param movedUp 是否因落点被占用而上移
     * @param cir 返回值回调
     */
    @Inject(method = "spawnMob", at = @At("HEAD"), cancellable = true)
    private static void wgf$guardSpawnEgg(EntityType<?> type, LivingEntity user, ItemStack itemStack,
                                          ServerLevel level, BlockPos spawnPos, boolean tryMoveDown,
                                          boolean movedUp, CallbackInfoReturnable<InteractionResult> cir) {
        if (FabricEventRegistrar.denySpawnEggUse(user, level, type, spawnPos)) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }
}
