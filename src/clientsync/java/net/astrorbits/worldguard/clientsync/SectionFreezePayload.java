package net.astrorbits.worldguard.clientsync;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务端发给客户端的冻结段掩码。
 *
 * <p>通道是 {@code worldguardfabric:section_freeze}。整包替换该玩家上一份掩码。
 * {@code generation} 是服务端快照代数，客户端只保存，不参与判断。
 * 均匀冻结的段只有段坐标。边界段再带 512 字节：第 {@code i} 格在字节 {@code i >> 3} 的第 {@code i & 7} 位，
 * 格序是 {@code ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)}。位为 1 表示该格的 {@code block-update} 有效拒绝。
 * 没出现的段全部允许。均匀段最多 {@link #MAX_UNIFORM} 个，边界段最多 {@link #MAX_BOUNDARY} 个，超出的读包直接失败。</p>
 *
 * @param generation 服务端快照代数
 * @param uniform 整段都拒绝的段坐标
 * @param boundary 段内只有一部分格子拒绝
 */
public record SectionFreezePayload(int generation, List<SectionFreezePayload.SectionPos> uniform,
                                   List<SectionFreezePayload.Boundary> boundary) implements CustomPacketPayload {

    /** 一次最多接收的均匀段数量。 */
    public static final int MAX_UNIFORM = 200_000;

    /** 一次最多接收的边界段数量。 */
    public static final int MAX_BOUNDARY = 8_192;

    /** 边界段位图的字节数，对应 4096 格。 */
    public static final int MASK_BYTES = 512;

    public static final Identifier ID = Identifier.fromNamespaceAndPath("worldguardfabric", "section_freeze");
    public static final Type<SectionFreezePayload> TYPE = new Type<>(ID);
    public static final StreamCodec<RegistryFriendlyByteBuf, SectionFreezePayload> CODEC = StreamCodec.of(
            SectionFreezePayload::write,
            SectionFreezePayload::read
    );

    /**
     * 注册到客户端方向的玩法阶段。完整模组和瘦模组都要在进游戏前各注册一次，但不能重复注册。
     */
    public static void register() {
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /**
     * 段内格子的序号。
     *
     * @param x 方块 X
     * @param y 方块 Y
     * @param z 方块 Z
     * @return {@code 0} 到 {@code 4095}
     */
    public static int cellIndex(int x, int y, int z) {
        return ((y & 15) << 8) | ((z & 15) << 4) | (x & 15);
    }

    /**
     * 位图里这一格是否冻结。
     *
     * @param mask 长度必须是 {@link #MASK_BYTES}
     * @param index {@link #cellIndex}
     * @return 该位为 1 时返回 {@code true}
     */
    public static boolean cellFrozen(byte[] mask, int index) {
        if (mask == null || mask.length != MASK_BYTES || index < 0 || index >= 4096) {
            return false;
        }
        return (mask[index >> 3] & (1 << (index & 7))) != 0;
    }

    private static void write(RegistryFriendlyByteBuf buf, SectionFreezePayload payload) {
        buf.writeVarInt(payload.generation);
        buf.writeVarInt(payload.uniform.size());
        for (SectionPos section : payload.uniform) {
            section.write(buf);
        }
        buf.writeVarInt(payload.boundary.size());
        for (Boundary section : payload.boundary) {
            section.write(buf);
        }
    }

    private static SectionFreezePayload read(RegistryFriendlyByteBuf buf) {
        int generation = buf.readVarInt();
        int uniformCount = buf.readVarInt();
        if (uniformCount < 0 || uniformCount > MAX_UNIFORM) {
            throw new IllegalArgumentException("uniform section count " + uniformCount);
        }
        List<SectionPos> uniform = new ArrayList<>(Math.min(uniformCount, 1024));
        for (int i = 0; i < uniformCount; i++) {
            uniform.add(SectionPos.read(buf));
        }
        int boundaryCount = buf.readVarInt();
        if (boundaryCount < 0 || boundaryCount > MAX_BOUNDARY) {
            throw new IllegalArgumentException("boundary section count " + boundaryCount);
        }
        List<Boundary> boundary = new ArrayList<>(Math.min(boundaryCount, 64));
        for (int i = 0; i < boundaryCount; i++) {
            boundary.add(Boundary.read(buf));
        }
        return new SectionFreezePayload(generation, uniform, boundary);
    }

    /**
     * 一个 16×16×16 段的坐标。
     *
     * @param x 段 X，等于方块 X 右移 4 位
     * @param y 段 Y
     * @param z 段 Z
     */
    public record SectionPos(int x, int y, int z) {
        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeInt(x);
            buf.writeInt(y);
            buf.writeInt(z);
        }

        private static SectionPos read(RegistryFriendlyByteBuf buf) {
            return new SectionPos(buf.readInt(), buf.readInt(), buf.readInt());
        }
    }

    /**
     * 边界段。{@code mask} 的长度必须是 {@link SectionFreezePayload#MASK_BYTES}。
     *
     * @param x 段 X
     * @param y 段 Y
     * @param z 段 Z
     * @param mask 4096 格的冻结位图
     */
    public record Boundary(int x, int y, int z, byte[] mask) {
        /**
         * @param x 段 X
         * @param y 段 Y
         * @param z 段 Z
         * @param mask 长度必须是 512
         */
        public Boundary {
            if (mask == null || mask.length != MASK_BYTES) {
                throw new IllegalArgumentException("boundary mask must be 512 bytes");
            }
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeInt(x);
            buf.writeInt(y);
            buf.writeInt(z);
            buf.writeBytes(mask);
        }

        private static Boundary read(RegistryFriendlyByteBuf buf) {
            int x = buf.readInt();
            int y = buf.readInt();
            int z = buf.readInt();
            byte[] mask = new byte[MASK_BYTES];
            buf.readBytes(mask);
            return new Boundary(x, y, z, mask);
        }
    }
}
