package net.momirealms.craftengine.bukkit.entity.furniture.hitbox;

import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBoxConfig;

public abstract class AbstractFurnitureHitBox implements FurnitureHitBox {
    protected final Furniture furniture;

    protected AbstractFurnitureHitBox(Furniture furniture) {
        this.furniture = furniture;
    }

    public abstract FurnitureHitBoxConfig<?> config();

    @Override
    public boolean canUseItemOn() {
        return config().canUseItemOn();
    }
}
