package net.momirealms.craftengine.core.plugin.dialog.input;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import net.momirealms.sparrow.nbt.StringTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class SingleOptionInput extends DialogInput<String> {
    private final int width;
    private final List<Entry> entries;
    private final boolean labelVisible;

    private SingleOptionInput(
            String key,
            int width,
            List<Entry> entries,
            Component label,
            boolean labelVisible,
            int maxBytes,
            int maxLength
    ) {
        super(key, label, 2L + maxBytes, 36L + 2L * maxLength);
        this.width = width;
        this.entries = entries;
        this.labelVisible = labelVisible;
    }

    @NotNull
    public static SingleOptionInput create(String key, Component label, List<Entry> entries) {
        return create(key, DEFAULT_WIDTH, entries, label, true);
    }

    @NotNull
    public static SingleOptionInput create(String key, int width, List<Entry> entries, Component label, boolean labelVisible) {
        List<Entry> options = List.copyOf(entries);
        return new SingleOptionInput(
                key,
                DialogWriter.checkWidth(width),
                options,
                label,
                labelVisible,
                checkEntries(options),
                maxIdLength(options)
        );
    }

    private static int checkEntries(List<Entry> entries) {
        if (entries.isEmpty()) {
            throw new IllegalArgumentException("Dialog options must not be empty");
        }
        Set<String> ids = entries.size() > 1 ? HashSet.newHashSet(entries.size()) : null;
        boolean selected = false;
        int maxBytes = 0;
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (ids != null && !ids.add(entry.id)) {
                throw new IllegalArgumentException("Duplicate dialog option: " + entry.id);
            }
            if (selected && entry.initial) {
                throw new IllegalArgumentException("Only one dialog option can be selected initially");
            }
            selected |= entry.initial;
            maxBytes = Math.max(maxBytes, encodedLength(entry.id));
        }
        return maxBytes;
    }

    private static int maxIdLength(List<Entry> entries) {
        int maxLength = 0;
        for (int i = 0; i < entries.size(); i++) {
            maxLength = Math.max(maxLength, entries.get(i).id.length());
        }
        return maxLength;
    }

    public int width() {
        return this.width;
    }

    public List<Entry> entries() {
        return this.entries;
    }

    public boolean labelVisible() {
        return this.labelVisible;
    }

    @Override
    @ApiStatus.Internal
    public void write(DialogWriter out) throws IOException {
        super.writeCommon(out, "single_option", this.width, this.labelVisible);
        out.list("options", this.entries.size());
        for (int i = 0; i < this.entries.size(); i++) {
            Entry entry = this.entries.get(i);
            out.string("id", entry.id);
            if (entry.display != null) {
                out.component("display", entry.display);
            }
            if (entry.initial) {
                out.bool("initial", true);
            }
            out.end();
        }
    }

    @Override
    @ApiStatus.Internal
    @Nullable
    public String read(@Nullable Tag tag) {
        if (tag instanceof StringTag text) {
            for (int i = 0; i < this.entries.size(); i++) {
                String id = this.entries.get(i).id;
                if (id.equals(text.value())) {
                    return id;
                }
            }
        }
        return null;
    }

    public static final class Entry {
        private final String id;
        @Nullable
        private final Component display;
        private final boolean initial;

        private Entry(String id, @Nullable Component display, boolean initial) {
            this.id = Objects.requireNonNull(id);
            this.display = display;
            this.initial = initial;
        }

        @NotNull
        public static Entry create(String id) {
            return create(id, null, false);
        }

        @NotNull
        public static Entry create(String id, @Nullable Component display) {
            return create(id, display, false);
        }

        @NotNull
        public static Entry create(String id, @Nullable Component display, boolean initial) {
            return new Entry(id, display, initial);
        }

        public String id() {
            return this.id;
        }

        @Nullable
        public Component display() {
            return this.display;
        }

        public boolean initial() {
            return this.initial;
        }
    }

    public static final class Builder {
        private final String key;
        private final Component label;
        private final List<Entry> entries;
        private final int maxBytes;
        private final int maxLength;
        private int width = DEFAULT_WIDTH;
        private boolean labelVisible = true;

        Builder(String key, Component label, List<Entry> entries) {
            this.key = key;
            this.label = Objects.requireNonNull(label);
            this.entries = List.copyOf(entries);
            this.maxBytes = checkEntries(this.entries);
            this.maxLength = maxIdLength(this.entries);
        }

        @NotNull
        public Builder width(int width) {
            this.width = DialogWriter.checkWidth(width);
            return this;
        }

        @NotNull
        public Builder labelVisible(boolean visible) {
            this.labelVisible = visible;
            return this;
        }

        @NotNull
        public SingleOptionInput build() {
            return new SingleOptionInput(
                    this.key,
                    this.width,
                    this.entries,
                    this.label,
                    this.labelVisible,
                    this.maxBytes,
                    this.maxLength
            );
        }
    }
}
