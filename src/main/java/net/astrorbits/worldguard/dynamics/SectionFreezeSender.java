package net.astrorbits.worldguard.dynamics;

import net.astrorbits.worldguard.clientsync.SectionFreezePayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 把玩家视距里 {@code block-update} 被拒绝的段发给客户端。
 *
 * <p>玩家进入视距、所在区块变化、视距变化、维度变化或快照代数变化时重发整份附近掩码。
 * 均匀冻结的段只带段坐标；边界段带 512 字节位图。掩码不含成员和其它开关。
 * 视距还是空的时候不记录已发送，下一刻再试。只在服务端主线程调用。</p>
 */
public final class SectionFreezeSender {

    private static final Map<ServerPlayer, Sent> SENT = new WeakHashMap<>();

    private SectionFreezeSender() {
    }

    /**
     * 给每个在线玩家补发已经过期的附近掩码。
     *
     * @param server 当前服务端
     */
    public static void tick(MinecraftServer server) {
        int generation = SectionUpdateCache.epoch();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!(player.level() instanceof ServerLevel level)) {
                continue;
            }
            ChunkTrackingView view = player.getChunkTrackingView();
            ChunkPos chunk = player.chunkPosition();
            if (view == null || !view.contains(chunk)) {
                SENT.remove(player);
                continue;
            }
            int distance = player.requestedViewDistance();
            String dimension = level.dimension().identifier().toString();
            Sent sent = SENT.get(player);
            if (sent != null && sent.generation == generation && sent.chunkX == chunk.x() && sent.chunkZ == chunk.z()
                    && sent.distance == distance && sent.dimension.equals(dimension)) {
                continue;
            }
            ServerPlayNetworking.send(player, payload(level, view, generation));
            SENT.put(player, new Sent(generation, chunk.x(), chunk.z(), distance, dimension));
        }
    }

    /**
     * 玩家离开时丢掉上次发送记录。
     *
     * @param player 离开的玩家
     */
    public static void forget(ServerPlayer player) {
        if (player != null) {
            SENT.remove(player);
        }
    }

    private static SectionFreezePayload payload(ServerLevel level, ChunkTrackingView view, int generation) {
        int minSection = SectionPos.blockToSectionCoord(level.getMinY());
        int maxSection = SectionPos.blockToSectionCoord(level.getMaxY() - 1);
        List<SectionFreezePayload.SectionPos> uniform = new ArrayList<>();
        List<SectionFreezePayload.Boundary> boundary = new ArrayList<>();
        view.forEach(chunk -> {
            for (int sectionY = minSection; sectionY <= maxSection; sectionY++) {
                byte[] mask = SectionUpdateCache.blockUpdateMask(level, chunk.x(), sectionY, chunk.z());
                if (mask == null) {
                    continue;
                }
                if (mask.length == 0) {
                    uniform.add(new SectionFreezePayload.SectionPos(chunk.x(), sectionY, chunk.z()));
                } else {
                    boundary.add(new SectionFreezePayload.Boundary(chunk.x(), sectionY, chunk.z(), mask));
                }
            }
        });
        return new SectionFreezePayload(generation, uniform, boundary);
    }

    private record Sent(int generation, int chunkX, int chunkZ, int distance, String dimension) {
    }
}
