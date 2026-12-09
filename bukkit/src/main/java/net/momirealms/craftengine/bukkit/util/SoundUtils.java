package net.momirealms.craftengine.bukkit.util;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.momirealms.craftengine.core.block.BlockSounds;
import net.momirealms.craftengine.core.sound.SoundData;
import net.momirealms.craftengine.core.sound.SoundSource;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.RegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.resources.ResourceKeyProxy;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundEventProxy;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.tags.TagKeyProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlockSoundSetProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SoundTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import org.bukkit.SoundCategory;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class SoundUtils {
    private SoundUtils() {}

    private static final Cache<Key, Object> SOUND_HOLDER_CACHE = Caffeine.newBuilder()
            .maximumSize(256)
            .build();
    private static final Map<String, BlockSounds> BLOCK_SOUNDS_CACHE = Collections.synchronizedMap(new HashMap<>());

    public static BlockSounds blockSoundsByName(String name) {
        return BLOCK_SOUNDS_CACHE.computeIfAbsent(name.toUpperCase(Locale.ROOT), key -> {
            Object soundType = VersionHelper.isOrAbove26_4
                    ? RegistryUtils.getRegistryValue(blockSoundRegistry(), KeyUtils.toIdentifier(key.toLowerCase(Locale.ROOT)))
                    : SoundTypeProxy.INSTANCE.getByName(key);
            return soundType == null ? null : fromNMSSoundType(soundType);
        });
    }

    public static BlockSounds fromNMSSoundType(Object soundType) {
        float volume = VersionHelper.isOrAbove26_4 ? BlockSoundSetProxy.INSTANCE.getVolume(soundType) : SoundTypeProxy.INSTANCE.getVolume(soundType);
        float pitch = VersionHelper.isOrAbove26_4 ? BlockSoundSetProxy.INSTANCE.getPitch(soundType) : SoundTypeProxy.INSTANCE.getPitch(soundType);
        return new BlockSounds(
                fromNMSSoundEvent(getBreakSound(soundType), volume, pitch * 0.8f),
                fromNMSSoundEvent(getStepSound(soundType), volume * 0.15f, pitch),
                fromNMSSoundEvent(getPlaceSound(soundType), volume, pitch * 0.8f),
                fromNMSSoundEvent(getHitSound(soundType), volume * 0.5f, pitch * 0.5f),
                fromNMSSoundEvent(getFallSound(soundType), volume * 0.5f, pitch * 0.75f)
        );
    }

    public static SoundData fromNMSSoundEvent(Object soundEvent, float volume, float pitch) {
        return new SoundData(KeyUtils.identifierToKey(SoundEventProxy.INSTANCE.getLocation(soundEvent)),
                SoundData.SoundValue.fixed(volume), SoundData.SoundValue.fixed(pitch));
    }

    // 高频发包路径用，避免每次 parse/create SoundEvent
    public static Object getOrCreateSoundHolder(Key key) {
        return SOUND_HOLDER_CACHE.get(key, k -> HolderProxy.INSTANCE.direct(SoundEventProxy.INSTANCE.createVariableRangeEvent(KeyUtils.toIdentifier(k))));
    }

    public static Enum<?> toNMS(SoundSource source) {
        return switch (source) {
            case BLOCK -> SoundSourceProxy.BLOCKS;
            case MUSIC -> SoundSourceProxy.MUSIC;
            case VOICE -> SoundSourceProxy.VOICE;
            case MASTER -> SoundSourceProxy.MASTER;
            case PLAYER -> SoundSourceProxy.PLAYERS;
            case RECORD -> SoundSourceProxy.RECORD;
            case AMBIENT -> SoundSourceProxy.AMBIENT;
            case HOSTILE -> SoundSourceProxy.HOSTILE;
            case NEUTRAL -> SoundSourceProxy.NEUTRAL;
            case WEATHER -> SoundSourceProxy.WEATHER;
            case UI -> SoundSourceProxy.UI;
        };
    }

    private static Object blockSoundRegistry() {
        return RegistryUtils.lookupOrThrow(RegistriesProxy.INSTANCE.getBlockSoundSet());
    }

    public static Object getSoundType(Object state) {
        if (!VersionHelper.isOrAbove26_4) {
            return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getSoundType(state);
        }
        Optional<Object> key = BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getSounds(state);
        if (key.isPresent()) {
            Object value = RegistryUtils.getRegistryValue(blockSoundRegistry(), ResourceKeyProxy.INSTANCE.getIdentifier(key.get()));
            if (value != null) {
                return value;
            }
        }
        return BlockSoundSetProxy.INSTANCE.empty();
    }

    private static Object soundEvent(Optional<Object> holder) {
        return HolderProxy.INSTANCE.value(holder.orElseGet(() -> getOrCreateSoundHolder(BlockSounds.EMPTY_SOUND.id())));
    }

    public static Object getBreakSound(Object soundType) {
        return VersionHelper.isOrAbove26_4 ?
                soundEvent(BlockSoundSetProxy.INSTANCE.getBreakSound(soundType)) :
                SoundTypeProxy.INSTANCE.getBreakSound(soundType);
    }

    public static Object getStepSound(Object soundType) {
        return VersionHelper.isOrAbove26_4 ?
                soundEvent(BlockSoundSetProxy.INSTANCE.getStepSound(soundType)) :
                SoundTypeProxy.INSTANCE.getStepSound(soundType);
    }

    public static Object getPlaceSound(Object soundType) {
        return VersionHelper.isOrAbove26_4 ?
                soundEvent(BlockSoundSetProxy.INSTANCE.getPlaceSound(soundType)) :
                SoundTypeProxy.INSTANCE.getPlaceSound(soundType);
    }

    public static Object getHitSound(Object soundType) {
        return VersionHelper.isOrAbove26_4 ?
                soundEvent(BlockSoundSetProxy.INSTANCE.getHitSound(soundType)) :
                SoundTypeProxy.INSTANCE.getHitSound(soundType);
    }

    public static Object getFallSound(Object soundType) {
        return VersionHelper.isOrAbove26_4 ?
                soundEvent(BlockSoundSetProxy.INSTANCE.getFallSound(soundType)) :
                SoundTypeProxy.INSTANCE.getFallSound(soundType);
    }

    public static void setBlockSounds(Object block, BlockSounds sounds) {
        if (!VersionHelper.isOrAbove26_4) {
            BlockBehaviourProxy.INSTANCE.setSoundType(block, toNMSSoundType(sounds));
            return;
        }
        // Tags belong to the sound set holder, so two sets with the same sounds can have different tags.
        String ids = sounds.breakSound().id() + "|" + sounds.stepSound().id() + "|" + sounds.placeSound().id() + "|" + sounds.hitSound().id() + "|" + sounds.fallSound().id();
        if (!sounds.tags().isEmpty()) {
            ids += "|" + sounds.tags();
        }
        Key id = Key.ce("block_sound/" + UUID.nameUUIDFromBytes(ids.getBytes(StandardCharsets.UTF_8)));
        Object registryKey = RegistriesProxy.INSTANCE.getBlockSoundSet();
        Object registry = RegistryUtils.lookupOrThrow(registryKey);
        Object identifier = KeyUtils.toIdentifier(id);
        synchronized (registry) {
            if (RegistryUtils.getRegistryValue(registry, identifier) == null) {
                Object value = toNMSSoundType(sounds);
                Set<Object> tags = sounds.tags().isEmpty() ? Set.of() : new HashSet<>();
                for (Key tag : sounds.tags()) {
                    tags.add(TagKeyProxy.INSTANCE.create(registryKey, KeyUtils.toIdentifier(tag)));
                }
                RegistryUtils.registerAndFreeze(registry, () -> RegistryUtils.registerBoundValue(registry, id, value, tags));
            }
        }
        Object key = ResourceKeyProxy.INSTANCE.create(registryKey, identifier);
        BlockBehaviourProxy.INSTANCE.setBlockSoundSet(block, Optional.of(key));
    }

    public static Object toNMSSoundType(BlockSounds sounds) {
        if (VersionHelper.isOrAbove26_4) {
            return BlockSoundSetProxy.INSTANCE.newInstance(1f, 1f,
                    Optional.of(getOrCreateSoundHolder(sounds.breakSound().id())),
                    Optional.of(getOrCreateSoundHolder(sounds.stepSound().id())),
                    Optional.of(getOrCreateSoundHolder(sounds.placeSound().id())),
                    Optional.of(getOrCreateSoundHolder(sounds.hitSound().id())),
                    Optional.of(getOrCreateSoundHolder(sounds.fallSound().id())));
        }
        return SoundTypeProxy.INSTANCE.newInstance(
                1f, 1f,
                createSoundEvent(sounds.breakSound().id()),
                createSoundEvent(sounds.stepSound().id()),
                createSoundEvent(sounds.placeSound().id()),
                createSoundEvent(sounds.hitSound().id()),
                createSoundEvent(sounds.fallSound().id())
        );
    }

    public static Object createSoundEvent(Key key) {
        return SoundEventProxy.INSTANCE.createVariableRangeEvent(KeyUtils.toIdentifier(key));
    }

    public static SoundCategory toBukkit(SoundSource source) {
        return switch (source) {
            case BLOCK -> SoundCategory.BLOCKS;
            case MUSIC -> SoundCategory.MUSIC;
            case VOICE -> SoundCategory.VOICE;
            case MASTER -> SoundCategory.MASTER;
            case PLAYER -> SoundCategory.PLAYERS;
            case RECORD -> SoundCategory.RECORDS;
            case AMBIENT -> SoundCategory.AMBIENT;
            case HOSTILE -> SoundCategory.HOSTILE;
            case NEUTRAL -> SoundCategory.NEUTRAL;
            case WEATHER -> SoundCategory.WEATHER;
            case UI -> SoundCategory.UI;
        };
    }
}
