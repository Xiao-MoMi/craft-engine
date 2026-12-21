package net.momirealms.craftengine.bedrock.geyser.item.component;

import org.cloudburstmc.nbt.NbtList;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtMapBuilder;
import org.cloudburstmc.nbt.NbtType;
import org.geysermc.geyser.registry.type.ItemMapping;
import org.geysermc.geyser.registry.type.ItemMappings;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class GeyserComponentEdit {
    final Palette palette;
    final NbtMapBuilder components;
    final NbtMapBuilder properties;
    private boolean propertiesChanged;

    private GeyserComponentEdit(NbtMap data, Palette palette) {
        this.palette = palette;
        NbtMap original = data.getCompound("components");
        this.components = original.toBuilder();
        this.properties = original.getCompound("item_properties").toBuilder();
    }

    NbtMap compound(String name) {
        return this.components.get(name) instanceof NbtMap value ? value : NbtMap.EMPTY;
    }

    void includeProperties() {
        if (!this.propertiesChanged) {
            this.propertiesChanged = true;
            this.components.putIfAbsent("item_properties", NbtMap.EMPTY);
        }
    }

    @SuppressWarnings("unchecked")
    List<String> tags() {
        if (this.components.get("item_tags") instanceof NbtList<?> tags && tags.getType() == NbtType.STRING) {
            return (List<String>) tags;
        }
        return List.of();
    }

    interface Patch extends GeyserItemComponentPatch {
        boolean update(GeyserComponentEdit edit);

        @Override
        default NbtMap apply(NbtMap data, ItemMappings mappings) {
            return this.applyWithPalette(data, new Palette(mappings));
        }

        default NbtMap applyWithPalette(NbtMap data, Palette palette) {
            GeyserComponentEdit edit = new GeyserComponentEdit(data, palette);
            if (!this.update(edit)) {
                return data;
            }
            if (edit.propertiesChanged) {
                edit.components.putCompound("item_properties", edit.properties.build());
            }
            return data.toBuilder().putCompound("components", edit.components.build()).build();
        }
    }

    static final class Palette {
        final ItemMappings mappings;
        private Map<String, ItemMapping> byName;

        Palette(ItemMappings mappings) {
            this.mappings = mappings;
        }

        @Nullable
        synchronized ItemMapping javaItem(String name) {
            if (this.byName == null) {
                // Geyser 的 getMapping(String) 会写入非线程安全的 WeakHashMap。按原数组顺序保留首个匹配项。
                ItemMapping[] items = this.mappings.getItems();
                Map<String, ItemMapping> index = HashMap.newHashMap(items.length);
                for (ItemMapping item : items) {
                    index.putIfAbsent(item.getJavaItem().javaIdentifier().toString(), item);
                }
                this.byName = index;
            }
            return this.byName.get(name);
        }
    }
}
