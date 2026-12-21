package net.momirealms.craftengine.core.world.chunk.packet;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.MiscUtils;
import net.momirealms.craftengine.core.world.chunk.EmptyPaletteStorage;
import net.momirealms.craftengine.core.world.chunk.PackedIntegerArray;
import net.momirealms.craftengine.core.world.chunk.PaletteStorage;
import net.momirealms.craftengine.core.world.chunk.PalettedContainer.PaletteProvider;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.function.IntUnaryOperator;

public final class BiomeContainer {
    private static final int SIZE = PaletteProvider.BIOME.getContainerSize();
    private static final int LINEAR_LIMIT = 16;
    private final FriendlyByteBuf source;
    private final int packedStart;
    private final int packedLength;
    private final int registrySize;
    private int bits;
    private int[] palette;
    private int paletteSize;
    private Int2IntOpenHashMap indices;
    private PaletteStorage storage;

    BiomeContainer(FriendlyByteBuf source, int packedLength, int registrySize, int bits, int @Nullable [] palette, int paletteSize) {
        this.source = source;
        this.packedStart = source.readerIndex();
        this.packedLength = packedLength;
        this.registrySize = registrySize;
        this.bits = bits;
        this.palette = palette;
        this.paletteSize = paletteSize;
    }

    public int size() {
        return SIZE;
    }

    public int bits() {
        return this.bits;
    }

    public int paletteSize() {
        return this.palette == null ? this.registrySize : this.paletteSize;
    }

    public int get(int x, int y, int z) {
        return this.get(PaletteProvider.BIOME.computeIndex(x, y, z));
    }

    public int get(int index) {
        int value = this.storage().get(index);
        return this.palette == null ? value : this.palette[value];
    }

    public void set(int x, int y, int z, int id) {
        this.set(PaletteProvider.BIOME.computeIndex(x, y, z), id);
    }

    public void set(int index, int id) {
        int value = this.index(id);
        this.storage().set(index, value);
    }

    public int swap(int x, int y, int z, int id) {
        return this.getAndSet(PaletteProvider.BIOME.computeIndex(x, y, z), id);
    }

    public int getAndSet(int index, int id) {
        int value = this.index(id);
        int previous = this.storage().getAndSet(index, value);
        return this.palette == null ? previous : this.palette[previous];
    }

    public boolean remap(IntUnaryOperator mapper) {
        boolean changed = false;
        if (this.palette != null) {
            // Local indices stay valid even when several IDs map to the same biome.
            for (int i = 0; i < this.paletteSize; i++) {
                int id = this.palette[i];
                int mapped = mapper.applyAsInt(id);
                if (id != mapped) {
                    this.palette[i] = mapped;
                    this.indices = null;
                    changed = true;
                }
            }
        } else {
            PaletteStorage storage = this.storage();
            for (int i = 0; i < SIZE; i++) {
                int id = storage.get(i);
                int mapped = mapper.applyAsInt(id);
                if (id != mapped) {
                    storage.set(i, mapped);
                    changed = true;
                }
            }
        }
        return changed;
    }

    private PaletteStorage storage() {
        if (this.storage == null) {
            if (this.bits == 0) {
                this.storage = EmptyPaletteStorage.forSize(SIZE);
            } else {
                PackedIntegerArray packed = new PackedIntegerArray(this.bits, SIZE);
                long[] data = packed.getData();
                for (int i = 0; i < data.length; i++) {
                    data[i] = this.source.getLong(this.packedStart + i * Long.BYTES);
                }
                this.storage = packed;
            }
        }
        return this.storage;
    }

    private int index(int id) {
        if (this.palette == null) {
            return id;
        }
        int index = this.findIndex(id);
        if (index >= 0) {
            return index;
        }
        if (this.paletteSize == this.palette.length) {
            index = this.reuseDuplicate();
            if (index < 0) {
                this.grow();
                if (this.palette == null) {
                    return id;
                }
            }
        }
        if (index < 0) {
            index = this.paletteSize++;
        }
        this.palette[index] = id;
        if (this.indices != null) {
            this.indices.put(id, index);
        }
        return index;
    }

    private int findIndex(int id) {
        if (this.paletteSize <= LINEAR_LIMIT) {
            for (int i = 0; i < this.paletteSize; i++) {
                if (this.palette[i] == id) {
                    return i;
                }
            }
            return -1;
        }
        if (this.indices == null) {
            this.indices = new Int2IntOpenHashMap(this.paletteSize);
            this.indices.defaultReturnValue(-1);
            for (int i = 0; i < this.paletteSize; i++) {
                this.indices.put(this.palette[i], i);
            }
        }
        return this.indices.get(id);
    }

    private int reuseDuplicate() {
        if (this.indices != null && this.indices.size() == this.paletteSize) {
            return -1;
        }
        // After a many-to-one remap, redirect a duplicate slot before reusing it.
        for (int i = 0; i < this.paletteSize; i++) {
            int target = this.findIndex(this.palette[i]);
            if (target != i) {
                PaletteStorage storage = this.storage();
                for (int j = 0; j < SIZE; j++) {
                    if (storage.get(j) == i) {
                        storage.set(j, target);
                    }
                }
                return i;
            }
        }
        return -1;
    }

    private void grow() {
        PaletteStorage previous = this.storage();
        if (this.bits == PaletteProvider.MAX_LOCAL_BIOME_BITS) {
            this.bits = MiscUtils.ceilLog2(this.registrySize);
            this.storage = new PackedIntegerArray(this.bits, SIZE);
            for (int i = 0; i < SIZE; i++) {
                this.storage.set(i, this.palette[previous.get(i)]);
            }
            this.palette = null;
            this.indices = null;
        } else {
            this.bits++;
            this.palette = Arrays.copyOf(this.palette, 1 << this.bits);
            this.storage = new PackedIntegerArray(this.bits, SIZE);
            if (this.bits > 1) {
                for (int i = 0; i < SIZE; i++) {
                    this.storage.set(i, previous.get(i));
                }
            }
        }
    }

    void writePacket(FriendlyByteBuf output, boolean hasArrayLength) {
        output.writeByte(this.bits);
        if (this.palette != null) {
            if (this.bits != 0) {
                output.writeVarInt(this.paletteSize);
            }
            for (int i = 0; i < this.paletteSize; i++) {
                output.writeVarInt(this.palette[i]);
            }
        }
        if (this.storage == null) {
            if (hasArrayLength) {
                output.writeVarInt(this.packedLength / Long.BYTES);
            }
            output.writeBytes(this.source, this.packedStart, this.packedLength);
        } else if (hasArrayLength) {
            output.writeLongArray(this.storage.getData());
        } else {
            output.writeFixedSizeLongArray(this.storage.getData());
        }
    }
}
