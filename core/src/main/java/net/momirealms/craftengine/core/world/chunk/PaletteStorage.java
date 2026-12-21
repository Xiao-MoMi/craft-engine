package net.momirealms.craftengine.core.world.chunk;

import java.util.function.IntConsumer;

public interface PaletteStorage {

    int swap(int index, int value);

    void set(int index, int value);

    default void fill(int value) {
        for (int i = 0, size = this.size(); i < size; i++) {
            this.set(i, value);
        }
    }

    int getAndSet(int index, int value);

    int get(int index);

    long[] getData();

    int size();

    int getElementBits();

    void forEach(IntConsumer action);

    void writePaletteIndices(int[] out);

    PaletteStorage copy();
}
