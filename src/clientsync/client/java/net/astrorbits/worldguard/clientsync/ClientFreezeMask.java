package net.astrorbits.worldguard.clientsync;

import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * 客户端保存的冻结段掩码。
 *
 * <p>只在客户端线程读写。收到 {@link SectionFreezePayload} 后整份替换。
 * 均匀段里的每一格都冻结。边界段按位图判断。没收到的段不冻结。
 * 方块坐标换成段坐标时用算术右移 4 位。</p>
 */
public final class ClientFreezeMask {

    private static final Map<Long, byte[]> SECTIONS = new HashMap<>();

    private ClientFreezeMask() {
    }

    /**
     * 用这一包替换当前掩码。
     *
     * @param payload 服务端发来的附近掩码，{@code null} 时清空
     */
    public static void replace(SectionFreezePayload payload) {
        SECTIONS.clear();
        if (payload == null) {
            return;
        }
        for (SectionFreezePayload.SectionPos section : payload.uniform()) {
            SECTIONS.put(key(section.x(), section.y(), section.z()), new byte[0]);
        }
        for (SectionFreezePayload.Boundary section : payload.boundary()) {
            SECTIONS.put(key(section.x(), section.y(), section.z()), section.mask());
        }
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
        byte[] mask = SECTIONS.get(key(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4));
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
