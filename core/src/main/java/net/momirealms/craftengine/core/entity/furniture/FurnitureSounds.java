package net.momirealms.craftengine.core.entity.furniture;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.sound.SoundData;

import java.util.Optional;

public final class FurnitureSounds {
    public static final FurnitureSounds EMPTY = new FurnitureSounds(Optional.empty(), Optional.empty(), Optional.empty());

    private final Optional<SoundData> breakSound;
    private final Optional<SoundData> placeSound;
    private final Optional<SoundData> hitSound;

    public FurnitureSounds(Optional<SoundData> breakSound, Optional<SoundData> placeSound, Optional<SoundData> hitSound) {
        this.breakSound = breakSound;
        this.placeSound = placeSound;
        this.hitSound = hitSound;
    }

    public static FurnitureSounds fromConfig(ConfigSection section) {
        if (section == null) {
            return EMPTY;
        }
        return new FurnitureSounds(
                SoundData.optional(section, "break", SoundData.SoundValue.FIXED_1, SoundData.SoundValue.FIXED_0_8),
                SoundData.optional(section, "place", SoundData.SoundValue.FIXED_1, SoundData.SoundValue.FIXED_0_8),
                SoundData.optional(section, "hit", SoundData.SoundValue.FIXED_1, SoundData.SoundValue.FIXED_0_5)
        );
    }

    public Optional<SoundData> breakSound() {
        return this.breakSound;
    }

    public Optional<SoundData> placeSound() {
        return this.placeSound;
    }

    public Optional<SoundData> hitSound() {
        return this.hitSound;
    }
}
