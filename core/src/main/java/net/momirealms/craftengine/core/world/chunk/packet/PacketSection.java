package net.momirealms.craftengine.core.world.chunk.packet;

import io.netty.handler.codec.DecoderException;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.IntIdentityList;
import net.momirealms.craftengine.core.util.MiscUtils;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.chunk.PalettedContainer.PaletteProvider;

/**
 * A section view valid while its source packet buffer remains readable.
 * Block accessors return source IDs; remapping only affects serialization.
 */
public abstract sealed class PacketSection permits SingleValueSection, LocalPaletteSection, GlobalPaletteSection {
    protected final FriendlyByteBuf source;
    protected final boolean hasArrayLength;
    private final int start;
    private final int headerLength;
    private final IntIdentityList biomeList;
    protected int[] blockStateMapper;
    private int biomeStart;
    private int biomeLength;
    private BiomeContainer biomeContainer;
    private boolean biomesChanged;

    protected PacketSection(FriendlyByteBuf source, IntIdentityList biomeList, int headerLength, boolean hasArrayLength) {
        this.source = source;
        this.biomeList = biomeList;
        this.start = source.readerIndex();
        this.headerLength = headerLength;
        this.hasArrayLength = hasArrayLength;
        source.skipBytes(headerLength);
    }

    public static PacketSection readPacket(FriendlyByteBuf source, IntIdentityList serverBlockList, IntIdentityList clientBlockList, IntIdentityList biomeList, boolean decodeBiomes) {
        return readPacket(source, serverBlockList, clientBlockList, biomeList, VersionHelper.isOrAbove26_1, !VersionHelper.isOrAbove1_21_5, decodeBiomes);
    }

    static PacketSection readPacket(FriendlyByteBuf source, IntIdentityList serverBlockList, IntIdentityList clientBlockList, IntIdentityList biomeList, boolean hasFluidCount, boolean hasArrayLength, boolean decodeBiomes) {
        int headerLength = hasFluidCount ? 4 : 2;
        int bits = source.getUnsignedByte(source.readerIndex() + headerLength);
        PacketSection section;
        if (bits == 0) {
            section = new SingleValueSection(source, biomeList, headerLength, hasArrayLength);
        } else if (bits <= 8) {
            section = new LocalPaletteSection(source, biomeList, headerLength, hasArrayLength);
        } else {
            section = new GlobalPaletteSection(source, biomeList, headerLength, hasArrayLength, MiscUtils.ceilLog2(serverBlockList.size()), MiscUtils.ceilLog2(clientBlockList.size()));
        }
        section.readBiomes(decodeBiomes);
        return section;
    }

    protected final int readStorageLength(int bits, int size) {
        int longs = bits == 0 ? 0 : (size + 64 / bits - 1) / (64 / bits);
        if (this.hasArrayLength && this.source.readVarInt() != longs) {
            throw new DecoderException("Invalid packed storage length for " + bits + " bits");
        }
        return longs * Long.BYTES;
    }

    private void readBiomes(boolean decode) {
        this.biomeStart = this.source.readerIndex();
        int bits = this.source.readUnsignedByte();
        int[] palette = null;
        int paletteSize = 0;
        if (bits <= PaletteProvider.MAX_LOCAL_BIOME_BITS) {
            paletteSize = bits == 0 ? 1 : this.source.readVarInt();
            if (paletteSize < 1 || paletteSize > 1 << bits) {
                throw new DecoderException("Invalid biome palette size: " + paletteSize);
            }
            if (decode) {
                palette = new int[1 << bits];
                for (int i = 0; i < paletteSize; i++) {
                    palette[i] = this.source.readVarInt();
                }
            } else {
                for (int i = 0; i < paletteSize; i++) {
                    this.source.readVarInt();
                }
            }
        } else {
            bits = MiscUtils.ceilLog2(this.biomeList.size());
        }
        int packedLength = this.readStorageLength(bits, PaletteProvider.BIOME.getContainerSize());
        if (decode) {
            this.biomeContainer = new BiomeContainer(this.source, packedLength, this.biomeList.size(), bits, palette, paletteSize);
        }
        this.source.skipBytes(packedLength);
        this.biomeLength = this.source.readerIndex() - this.biomeStart;
    }

    // Call markBiomesChanged() after modifying the returned container.
    public final BiomeContainer biomeContainer() {
        if (this.biomeContainer == null) {
            int readerIndex = this.source.readerIndex();
            try {
                this.source.readerIndex(this.biomeStart);
                this.readBiomes(true);
            } finally {
                this.source.readerIndex(readerIndex);
            }
        }
        return this.biomeContainer;
    }

    public final void markBiomesChanged() {
        this.biomesChanged = true;
    }

    public final boolean remap(int[] mappings) {
        boolean changed = this.hasRemappedBlockStates(mappings);
        this.blockStateMapper = changed ? mappings : null;
        return changed;
    }

    public abstract int sourceBlockState(int index);

    public abstract void forEachBlockState(BlockStateConsumer consumer);

    protected abstract boolean hasRemappedBlockStates(int[] mappings);

    protected abstract void writeBlockStates(FriendlyByteBuf output);

    protected boolean needsBlockStateRewrite() {
        return this.blockStateMapper != null;
    }

    public final void writePacket(FriendlyByteBuf output) {
        if (!this.biomesChanged && !this.needsBlockStateRewrite()) {
            output.writeBytes(this.source, this.start, this.biomeStart + this.biomeLength - this.start);
            return;
        }
        output.writeBytes(this.source, this.start, this.headerLength);
        this.writeBlockStates(output);
        if (!this.biomesChanged) {
            output.writeBytes(this.source, this.biomeStart, this.biomeLength);
        } else {
            this.biomeContainer.writePacket(output, this.hasArrayLength);
        }
    }

    @FunctionalInterface
    public interface BlockStateConsumer {
        void accept(int index, int state);
    }
}
