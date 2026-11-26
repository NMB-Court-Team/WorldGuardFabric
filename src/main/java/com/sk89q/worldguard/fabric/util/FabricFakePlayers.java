package com.sk89q.worldguard.fabric.util;

import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/**
 * 识别不参与区域建造与交互保护的假人。
 *
 * <p>与上游 {@code InteropUtils.isFakePlayer} 对应的三类是：带 {@code NPC} 标记的
 * 玩家、Forge 假人使用的固定 UUID，以及名字以方括号开头并结尾的玩家。PvP
 * 不读取这里的结果。</p>
 */
public final class FabricFakePlayers {

    /**
     * Minecraft Forge {@code FakePlayerFactory} 使用的假人 UUID。
     */
    private static final UUID FORGE_FAKE_PLAYER =
            UUID.fromString("41c82c87-7afb-4024-ba57-13d2c99cae77");

    private FabricFakePlayers() {
    }

    /**
     * 判断玩家是否属于假人绕过的三类之一。
     *
     * @param player 玩家
     * @return 是否为假人
     */
    public static boolean isFakePlayer(Player player) {
        if (player.getUUID().equals(FORGE_FAKE_PLAYER)) {
            return true;
        }
        if (bracketed(player.getScoreboardName()) || bracketed(player.getName().getString())) {
            return true;
        }
        return isNpc(player);
    }

    /**
     * 名字至少三个字符，且首尾都是方括号。
     *
     * @param name 玩家名字
     * @return 是否为方括号名字
     */
    private static boolean bracketed(String name) {
        return name.length() >= 3 && name.charAt(0) == '[' && name.charAt(name.length() - 1) == ']';
    }

    /**
     * 原版没有 Bukkit 的 NPC 元数据。模组通常给实体打上 {@code NPC} 标签，
     * 或使用类名包含 {@code NPC}、二进制名以 {@code FakePlayer} 结尾的玩家实现。
     *
     * @param player 玩家
     * @return 是否按 NPC 处理
     */
    private static boolean isNpc(Player player) {
        if (player.entityTags().contains("NPC")) {
            return true;
        }
        String typeName = player.getClass().getName();
        return typeName.contains("NPC") || typeName.endsWith("FakePlayer");
    }
}
