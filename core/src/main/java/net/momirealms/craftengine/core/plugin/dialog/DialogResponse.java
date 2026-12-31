package net.momirealms.craftengine.core.plugin.dialog;

import net.kyori.adventure.nbt.api.BinaryTagHolder;
import net.momirealms.craftengine.core.plugin.dialog.input.DialogInput;
import net.momirealms.craftengine.core.plugin.dialog.internal.IndexedDialogInputs;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.adventure.NBTTagHolder;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class DialogResponse {
    private static final int INPUT_INDEX_THRESHOLD = 64;
    private static final DialogResponse EMPTY = new DialogResponse(new CompoundTag(), List.of(), null);
    private final CompoundTag payload;
    private final List<DialogInput<?>> inputs;
    @Nullable
    private final Object values;

    private DialogResponse(CompoundTag payload, List<DialogInput<?>> inputs, @Nullable Object values) {
        this.payload = payload;
        this.inputs = inputs;
        this.values = values;
    }

    @ApiStatus.Internal
    @Nullable
    public static DialogResponse read(List<DialogInput<?>> inputs, @Nullable CompoundTag payload) {
        int size = inputs.size();
        if (size == 0) {
            return payload == null || payload.isEmpty() ? EMPTY : null;
        }
        if (payload == null || payload.size() != size) {
            return null;
        }
        if (size == 1) {
            DialogInput<?> input = inputs.getFirst();
            Object value = input.read(payload.get(input.key()));
            return value == null ? null : new DialogResponse(payload, inputs, value);
        }
        Object[] values = new Object[size];
        for (int i = 0; i < size; i++) {
            DialogInput<?> input = inputs.get(i);
            Object value = input.read(payload.get(input.key()));
            if (value == null) {
                return null;
            }
            values[i] = value;
        }
        return new DialogResponse(payload, inputs, values);
    }

    public BinaryTagHolder payload() {
        return NBTTagHolder.of(this.payload.deepClone());
    }

    @SuppressWarnings("unchecked")
    public <T> T get(DialogInput<T> input) {
        int index = this.indexOf(input);
        if (index < 0) {
            throw new IllegalArgumentException("Dialog input does not belong to this page: " + input.key());
        }
        return (T) this.valueAt(index);
    }

    private int indexOf(DialogInput<?> input) {
        // Reference comparisons are cheap on medium forms. A key match still requires the original input.
        int size = this.inputs.size();
        if (size >= INPUT_INDEX_THRESHOLD && this.inputs instanceof IndexedDialogInputs indexed) {
            int index = indexed.indexOfKey(input.key());
            return index >= 0 && indexed.get(index) == input ? index : -1;
        }
        for (int i = 0; i < size; i++) {
            if (this.inputs.get(i) == input) {
                return i;
            }
        }
        return -1;
    }

    @Nullable
    public String getText(String key) {
        return this.value(key) instanceof String text ? text : null;
    }

    @Nullable
    public Boolean getBoolean(String key) {
        return this.value(key) instanceof Boolean value ? value : null;
    }

    @Nullable
    public Float getFloat(String key) {
        return this.value(key) instanceof Float value ? value : null;
    }

    @Nullable
    private Object value(String key) {
        if (this.inputs instanceof IndexedDialogInputs indexed) {
            int index = indexed.indexOfKey(key);
            return index < 0 ? null : this.valueAt(index);
        }
        for (int i = 0; i < this.inputs.size(); i++) {
            if (this.inputs.get(i).key().equals(key)) {
                return this.valueAt(i);
            }
        }
        return null;
    }

    @Nullable
    private Object valueAt(int index) {
        return this.values instanceof Object[] values ? values[index] : this.values;
    }
}
