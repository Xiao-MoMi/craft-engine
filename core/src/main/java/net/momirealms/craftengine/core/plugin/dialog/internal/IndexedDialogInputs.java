package net.momirealms.craftengine.core.plugin.dialog.internal;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.momirealms.craftengine.core.plugin.dialog.input.DialogInput;
import org.jetbrains.annotations.ApiStatus;

import java.util.AbstractList;
import java.util.List;
import java.util.RandomAccess;

@ApiStatus.Internal
public final class IndexedDialogInputs extends AbstractList<DialogInput<?>> implements RandomAccess {
    private static final int KEY_INDEX_THRESHOLD = 8;
    private final DialogInput<?>[] inputs;
    private final Object2IntOpenHashMap<String> indices;

    private IndexedDialogInputs(List<? extends DialogInput<?>> inputs) {
        this.inputs = inputs.toArray(DialogInput<?>[]::new);
        this.indices = new Object2IntOpenHashMap<>(this.inputs.length);
        this.indices.defaultReturnValue(-1);
        for (int i = 0; i < this.inputs.length; i++) {
            String key = this.inputs[i].key();
            if (this.indices.put(key, i) != -1) {
                throw new IllegalArgumentException("Duplicate dialog input key " + key);
            }
        }
    }

    public static List<DialogInput<?>> copyOf(List<? extends DialogInput<?>> inputs) {
        if (inputs instanceof IndexedDialogInputs indexed) {
            return indexed;
        }
        if (inputs.size() >= KEY_INDEX_THRESHOLD) {
            return new IndexedDialogInputs(inputs);
        }
        List<DialogInput<?>> copy = List.copyOf(inputs);
        for (int i = 1; i < copy.size(); i++) {
            String key = copy.get(i).key();
            for (int j = 0; j < i; j++) {
                if (key.equals(copy.get(j).key())) {
                    throw new IllegalArgumentException("Duplicate dialog input key " + key);
                }
            }
        }
        return copy;
    }

    public int indexOfKey(String key) {
        return this.indices.getInt(key);
    }

    @Override
    public DialogInput<?> get(int index) {
        return this.inputs[index];
    }

    @Override
    public int size() {
        return this.inputs.length;
    }
}
