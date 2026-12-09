package net.momirealms.craftengine.bukkit.block.behavior;

import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.sound.SoundData;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundEventProxy;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.util.RandomSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelAccessorProxy;

import java.util.Optional;

public class RandomTickSoundBlockBehavior extends BukkitBlockBehavior {
    public static final BlockBehaviorFactory<RandomTickSoundBlockBehavior> FACTORY = new Factory();
    public final SoundData randomSound;
    public final float chance;

    private RandomTickSoundBlockBehavior(BlockDefinition blockDefinition, SoundData randomSound, float chance) {
        super(blockDefinition);
        this.randomSound = randomSound;
        this.chance = Math.clamp(chance, 0.0f, 1.0f);
    }

    @Override
    public void randomTick(Object thisBlock, Object[] args) {
        if (this.randomSound == null) {
            return;
        }

        if (this.chance < 1.0f && RandomSourceProxy.INSTANCE.nextInt(args[3], 1000) >= this.chance * 1000) return;

        Object sound = SoundEventProxy.INSTANCE.create(KeyUtils.toIdentifier(this.randomSound.id()), Optional.empty());
        if (VersionHelper.isOrAbove1_21_5) {
            LevelAccessorProxy.INSTANCE.playSound$0(args[1], null, args[2], sound, SoundSourceProxy.BLOCKS,
                    this.randomSound.volume().get(), this.randomSound.pitch().get());
        } else {
            LevelAccessorProxy.INSTANCE.playSound$1(args[1], null, args[2], sound, SoundSourceProxy.BLOCKS,
                    this.randomSound.volume().get(), this.randomSound.pitch().get());
        }
    }

    private static class Factory implements BlockBehaviorFactory<RandomTickSoundBlockBehavior> {

        @Override
        public RandomTickSoundBlockBehavior create(BlockDefinition block, ConfigSection section) {
            SoundData randomSound = section.getValue("sound", v -> SoundData.fromConfig(v, SoundData.SoundValue.FIXED_1, SoundData.SoundValue.RANGED_0_9_1));
            float chance = section.getFloat("chance", 1.0f);
            return new RandomTickSoundBlockBehavior(block, randomSound, chance);
        }
    }
}