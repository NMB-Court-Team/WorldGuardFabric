package net.astrorbits.worldguard.clientsync;

import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * 客户端保存的冻结段掩码。
 *
 * <p>只在客户端线程读写；收到 {@link SectionFreezePayload} 时整份换掉一个只读快照，
 * 正在跑的邻居更新读到的要么是旧快照、要么是新快照，不会读到改到一半的表。
 * 均匀段里的每一格都冻结。边界段按位图判断。没收到的段不冻结。
 * 方块坐标换成段坐标时用算术右移 4 位。</p>
 */
public final class ClientFreezeMask {

    /** 整段冻结时共用的空位图，长度 0 与协议里的含义一致。 */
    private static final byte[] ALL_FROZEN = new byte[0];

    /** 当前快照；替换时整体换引用，不在旧表上原地改。 */
    private static volatile Map<Long, byte[]> sections = Map.of();

    private ClientFreezeMask() {
    }

    /**
     * 用这一包替换当前掩码。
     *
     * @param payload 服务端发来的附近掩码，{@code null} 时清空
     */
    public static void replace(SectionFreezePayload payload) {
        if (payload == null) {
            sections = Map.of();
            return;
        }
        Map<Long, byte[]> next = new HashMap<>();
        for (SectionFreezePayload.SectionPos section : payload.uniform()) {
            next.put(key(section.x(), section.y(), section.z()), ALL_FROZEN);
        }
        for (SectionFreezePayload.Boundary section : payload.boundary()) {
            next.put(key(section.x(), section.y(), section.z()), section.mask());
        }
        // 发布后不再修改，读侧只做 get，因此不需要加锁。
        sections = next.isEmpty() ? Map.of() : next;
    }

    /**
     * 清空掩码。断线时调用，避免把上一台服务器的冻结段带进下一次游戏。
     */
    public static void clear() {
        sections = Map.of();
    }

    /**
     * 这一格是否应取消客户端邻居更新。
     *
     * @param pos 方块坐标
     * @return 掩码标记了该格时返回 {@code true}
     */
    public static boolean frozen(BlockPos pos) {
        if (pos == null) {
            return false;
        }
        Map<Long, byte[]> snapshot = sections;
        if (snapshot.isEmpty()) {
            return false;
        }
        byte[] mask = snapshot.get(key(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4));
        if (mask == null) {
            return false;
        }
        if (mask.length == 0) {
            return true;
        }
        return SectionFreezePayload.cellFrozen(mask, SectionFreezePayload.cellIndex(pos.getX(), pos.getY(), pos.getZ()));
    }

    private static long key(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | ((long) y & 0xFFFL);
    }
}
