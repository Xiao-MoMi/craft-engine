package net.momirealms.craftengine.core.block;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.sound.SoundData;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class BlockSounds {
    /*
    Fall 0.5 0.75
    Place 1 0.8
    Step 0.15 1
    Hit 0.5 0.5
    Break 1 0.8
    Land 0.3 1
    Destroy 1 1
     */
    public static final BlockSounds EMPTY = new BlockSounds(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

    private final Optional<SoundData> breakSound;
    private final Optional<SoundData> stepSound;
    private final Optional<SoundData> placeSound;
    private final Optional<SoundData> hitSound;
    private final Optional<SoundData> fallSound;
    private final List<Key> tags;

    public BlockSounds(Optional<SoundData> breakSound, Optional<SoundData> stepSound, Optional<SoundData> placeSound, Optional<SoundData> hitSound, Optional<SoundData> fallSound) {
        this(breakSound, stepSound, placeSound, hitSound, fallSound, List.of());
    }

    private BlockSounds(Optional<SoundData> breakSound, Optional<SoundData> stepSound, Optional<SoundData> placeSound, Optional<SoundData> hitSound, Optional<SoundData> fallSound, List<Key> tags) {
        this.tags = tags;
        this.breakSound = breakSound;
        this.stepSound = stepSound;
        this.placeSound = placeSound;
        this.hitSound = hitSound;
        this.fallSound = fallSound;
    }

    public static BlockSounds fromConfig(ConfigSection section) {
        if (section == null) {
            return EMPTY;
        }
        List<Key> tags = List.of();
        if (VersionHelper.isOrAbove26_4 && section.containsKey("tags")) {
            tags = section.getList("tags", value -> {
                String tag = value.getAsString();
                return tag.startsWith("#") ? Key.of(tag.substring(1)) : value.getAsIdentifier();
            }).stream().distinct().sorted(Comparator.comparing(Key::namespace).thenComparing(Key::value)).toList();
        }
        return new BlockSounds(
                SoundData.optional(section, "break", SoundData.SoundValue.FIXED_1, SoundData.SoundValue.FIXED_0_8),
                SoundData.optional(section, "step", SoundData.SoundValue.FIXED_0_15, SoundData.SoundValue.FIXED_1),
                SoundData.optional(section, "place", SoundData.SoundValue.FIXED_1, SoundData.SoundValue.FIXED_0_8),
                SoundData.optional(section, "hit", SoundData.SoundValue.FIXED_0_5, SoundData.SoundValue.FIXED_0_5),
                SoundData.optional(section, "fall", SoundData.SoundValue.FIXED_0_5, SoundData.SoundValue.FIXED_0_75),
                tags
        );
    }

    public List<Key> tags() {
        return this.tags;
    }

    public Optional<SoundData> breakSound() {
        return this.breakSound;
    }

    public Optional<SoundData> stepSound() {
        return this.stepSound;
    }

    public Optional<SoundData> placeSound() {
        return this.placeSound;
    }

    public Optional<SoundData> hitSound() {
        return this.hitSound;
    }

    public Optional<SoundData> fallSound() {
        return this.fallSound;
    }
}
