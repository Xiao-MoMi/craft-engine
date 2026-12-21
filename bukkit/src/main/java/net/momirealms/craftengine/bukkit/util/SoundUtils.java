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
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.*;

public final class SoundUtils {
    private SoundUtils() {}

    private static final Cache<Key, Object> SOUND_HOLDER_CACHE = Caffeine.newBuilder()
            .maximumSize(256)
            .build();
    private static final Map<String, BlockSounds> BLOCK_SOUNDS_CACHE = Collections.synchronizedMap(new HashMap<>());

    public static void playBlockSound(Location location, Optional<SoundData> sound) {
        if (sound.isPresent()) {
            SoundData data = sound.get();
            location.getWorld().playSound(location, data.id().toString(), SoundCategory.BLOCKS, data.volume().get(), data.pitch().get());
        }
    }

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

    public static Optional<SoundData> fromNMSSoundEvent(@Nullable Object soundEvent, float volume, float pitch) {
        if (soundEvent == null) {
            return Optional.empty();
        }
        Key id = KeyUtils.identifierToKey(SoundEventProxy.INSTANCE.getLocation(soundEvent));
        if (!VersionHelper.isOrAbove26_4 && SoundData.LEGACY_EMPTY_ID.equals(id)) {
            return Optional.empty();
        }
        return Optional.of(new SoundData(id, SoundData.SoundValue.fixed(volume), SoundData.SoundValue.fixed(pitch)));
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

    private static Optional<Object> soundHolder(Optional<SoundData> sound) {
        return sound.isPresent() ? Optional.of(getOrCreateSoundHolder(sound.get().id())) : Optional.empty();
    }

    private static Object legacySoundEvent(Optional<SoundData> sound) {
        return createSoundEvent(sound.isPresent() ? sound.get().id() : SoundData.LEGACY_EMPTY_ID);
    }

    private static String soundId(Optional<SoundData> sound) {
        return sound.isPresent() ? sound.get().id().asString() : "";
    }

    @Nullable
    private static Object soundEvent(Optional<Object> holder) {
        return holder.isPresent() ? HolderProxy.INSTANCE.value(holder.get()) : null;
    }

    @Nullable
    public static Object getBreakSound(Object soundType) {
        return VersionHelper.isOrAbove26_4 ? soundEvent(BlockSoundSetProxy.INSTANCE.getBreakSound(soundType)) : SoundTypeProxy.INSTANCE.getBreakSound(soundType);
    }

    @Nullable
    public static Object getStepSound(Object soundType) {
        return VersionHelper.isOrAbove26_4 ? soundEvent(BlockSoundSetProxy.INSTANCE.getStepSound(soundType)) : SoundTypeProxy.INSTANCE.getStepSound(soundType);
    }

    @Nullable
    public static Object getPlaceSound(Object soundType) {
        return VersionHelper.isOrAbove26_4 ? soundEvent(BlockSoundSetProxy.INSTANCE.getPlaceSound(soundType)) : SoundTypeProxy.INSTANCE.getPlaceSound(soundType);
    }

    @Nullable
    public static Object getHitSound(Object soundType) {
        return VersionHelper.isOrAbove26_4 ? soundEvent(BlockSoundSetProxy.INSTANCE.getHitSound(soundType)) : SoundTypeProxy.INSTANCE.getHitSound(soundType);
    }

    @Nullable
    public static Object getFallSound(Object soundType) {
        return VersionHelper.isOrAbove26_4 ? soundEvent(BlockSoundSetProxy.INSTANCE.getFallSound(soundType)) : SoundTypeProxy.INSTANCE.getFallSound(soundType);
    }

    public static void setBlockSounds(Object block, BlockSounds sounds) {
        if (!VersionHelper.isOrAbove26_4) {
            BlockBehaviourProxy.INSTANCE.setSoundType(block, toNMSSoundType(sounds));
            return;
        }
        // Tags belong to the sound set holder, so two sets with the same sounds can have different tags.
        String ids = soundId(sounds.breakSound()) + "|" + soundId(sounds.stepSound()) + "|" + soundId(sounds.placeSound()) + "|" + soundId(sounds.hitSound()) + "|" + soundId(sounds.fallSound());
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
                    soundHolder(sounds.breakSound()),
                    soundHolder(sounds.stepSound()),
                    soundHolder(sounds.placeSound()),
                    soundHolder(sounds.hitSound()),
                    soundHolder(sounds.fallSound()));
        }
        return SoundTypeProxy.INSTANCE.newInstance(
                1f, 1f,
                legacySoundEvent(sounds.breakSound()),
                legacySoundEvent(sounds.stepSound()),
                legacySoundEvent(sounds.placeSound()),
                legacySoundEvent(sounds.hitSound()),
                legacySoundEvent(sounds.fallSound())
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
