package net.momirealms.craftengine.core.pack.bedrock.item;

import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.momirealms.craftengine.bedrock.PlayerHeadList;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.StringTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class PlayerHeadAliases {
    private final Object2ObjectLinkedOpenHashMap<Object, String> byOwner = new Object2ObjectLinkedOpenHashMap<>();
    private final Object2ObjectOpenHashMap<String, List<Object>> byHash = new Object2ObjectOpenHashMap<>();

    PlayerHeadAliases(@Nullable CompoundTag saved) {
        if (saved == null) {
            return;
        }
        for (Map.Entry<String, Tag> entry : saved.entrySet()) {
            String key = entry.getKey();
            if (entry.getValue() instanceof StringTag hash && PlayerHeadList.isValidHash(hash.getAsString()) && !key.isBlank()) {
                UUID id = PlayerHeadList.parseUuid(key);
                this.put(id != null ? id : key.toLowerCase(Locale.ROOT), hash.getAsString());
            }
        }
    }

    boolean put(Object owner, String hash) {
        String previous = this.byOwner.putAndMoveToLast(owner, hash);
        if (hash.equals(previous)) {
            return false;
        }
        if (previous != null) {
            this.unlink(previous, owner);
        }
        List<Object> owners = this.byHash.get(hash);
        if (owners == null) {
            this.byHash.put(hash, List.of(owner));
        } else if (owners.size() == 1) {
            List<Object> pair = new ArrayList<>(2);
            pair.add(owners.getFirst());
            pair.add(owner);
            this.byHash.put(hash, pair);
        } else {
            owners.add(owner);
        }
        return true;
    }

    boolean forget(Object owner) {
        String hash = this.byOwner.remove(owner);
        if (hash == null) {
            return false;
        }
        this.unlink(hash, owner);
        return true;
    }

    boolean trim(long capacity) {
        boolean changed = this.byOwner.size() > capacity;
        while (this.byOwner.size() > capacity) {
            Object oldest = this.byOwner.firstKey();
            this.unlink(this.byOwner.removeFirst(), oldest);
        }
        return changed;
    }

    private void unlink(String hash, Object owner) {
        List<Object> owners = this.byHash.get(hash);
        if (owners.size() == 1) {
            this.byHash.remove(hash);
        } else {
            owners.remove(owner);
        }
    }

    void removeHash(String hash) {
        List<Object> owners = this.byHash.remove(hash);
        if (owners != null) {
            this.removeOwners(owners);
        }
    }

    private void removeOwners(List<Object> owners) {
        for (int i = 0; i < owners.size(); i++) {
            this.byOwner.remove(owners.get(i));
        }
    }

    boolean retain(Set<String> collected, Set<String> fixed) {
        boolean changed = false;
        ObjectIterator<Object2ObjectMap.Entry<String, List<Object>>> iterator = this.byHash.object2ObjectEntrySet().fastIterator();
        while (iterator.hasNext()) {
            Map.Entry<String, List<Object>> entry = iterator.next();
            String hash = entry.getKey();
            if (!collected.contains(hash) && !fixed.contains(hash)) {
                this.removeOwners(entry.getValue());
                iterator.remove();
                changed = true;
            }
        }
        return changed;
    }

    Map<Object, String> snapshot() {
        return this.byOwner.isEmpty() ? Map.of() : this.byOwner.clone();
    }

    static PlayerHeadList select(String[] hashes, Set<String> fixed, Map<Object, String> aliases, Map<String, Set<String>> models, Set<String> ordinary) {
        List<String> published = Arrays.asList(hashes);
        if (aliases.isEmpty() && models.isEmpty() && ordinary.isEmpty()) {
            return new PlayerHeadList(published, Map.of(), Map.of(), Map.of(), Set.of());
        }
        Set<String> selected = new ObjectOpenHashSet<>(hashes);
        if (!ordinary.isEmpty()) {
            ordinary.retainAll(selected);
        }
        if (!models.isEmpty()) {
            models.keySet().removeIf(hash -> !selected.contains(hash) && !fixed.contains(hash));
        }
        Map<String, String> names = new Object2ObjectOpenHashMap<>();
        Map<UUID, String> uuids = new Object2ObjectOpenHashMap<>();
        aliases.forEach((owner, hash) -> {
            if (selected.contains(hash) || fixed.contains(hash)) {
                if (owner instanceof UUID id) {
                    uuids.put(id, hash);
                } else {
                    names.put((String) owner, hash);
                }
            }
        });
        return new PlayerHeadList(published, names, uuids, models, ordinary);
    }

    CompoundTag save(Set<String> collected, Set<String> fixed) {
        CompoundTag saved = new CompoundTag();
        this.byOwner.forEach((owner, hash) -> {
            if (collected.contains(hash) || fixed.contains(hash)) {
                saved.putString(owner.toString(), hash);
            }
        });
        return saved;
    }
}
