package net.momirealms.craftengine.core.entity.furniture.tick;

import net.momirealms.craftengine.core.entity.furniture.Furniture;

public class TickingFurnitureImpl implements TickingFurniture {
    private final Furniture furniture;
    private final FurnitureTicker ticker;

    public TickingFurnitureImpl(Furniture furniture, FurnitureTicker ticker) {
        this.furniture = furniture;
        this.ticker = ticker;
    }

    @Override
    public void tick() {
        this.ticker.tick();
    }

    @Override
    public boolean isValid() {
        return this.furniture.isValid();
    }

    @Override
    public int entityId() {
        return this.furniture.entityId();
    }
}
