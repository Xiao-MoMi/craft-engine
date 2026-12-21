package net.momirealms.craftengine.core.attribute;

import net.momirealms.craftengine.core.customdata.CustomDataKey;
import net.momirealms.craftengine.core.entity.LivingEntity;
import net.momirealms.craftengine.core.util.CustomDataSerializer;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.Tag;

public record PlayerHealthSnapshot(double health, double maxHealth) {
    static final CustomDataKey<PlayerHealthSnapshot> DATA_KEY = new CustomDataKey<>(Key.ce("player_health"), new CustomDataSerializer<>() {
        @Override
        public Tag serialize(PlayerHealthSnapshot snapshot) {
            CompoundTag tag = new CompoundTag();
            tag.putDouble("health", snapshot.health);
            tag.putDouble("max_health", snapshot.maxHealth);
            return tag;
        }

        @Override
        public PlayerHealthSnapshot deserialize(Tag tag) {
            if (tag instanceof CompoundTag data) {
                return new PlayerHealthSnapshot(data.getDouble("health", 0), data.getDouble("max_health", 0));
            }
            return new PlayerHealthSnapshot(0, 0);
        }
    });

    static void restoreOnJoin(LivingEntity player, float maxHealth) {
        PlayerHealthSnapshot saved = player.getCustomData(DATA_KEY);
        if (saved == null) {
            return;
        }
        player.removeCustomData(DATA_KEY);
        saved.restore(player, maxHealth);
    }

    void restore(LivingEntity player, float maxHealth) {
        if (this.health > 0 && this.health <= this.maxHealth && Double.isFinite(this.maxHealth) && player.isAlive()) {
            float health = (float) (this.health / this.maxHealth * maxHealth);
            if (health > 0 && Float.isFinite(health)) {
                player.setHealth(health);
            }
        }
    }
}
