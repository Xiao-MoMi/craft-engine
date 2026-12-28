package net.momirealms.craftengine.core.item.equipment;

import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;

import java.nio.file.Path;

public interface EquipmentFactory<E extends Equipment> {

    E create(Pack pack, Path path, Key id, ConfigSection section);
}
