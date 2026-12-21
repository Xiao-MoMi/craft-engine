package net.momirealms.craftengine.core.block.setting;

import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.ConfigConstants;
import net.momirealms.craftengine.core.plugin.config.ConfigValue;
import net.momirealms.craftengine.core.plugin.config.KnownResourceException;
import net.momirealms.craftengine.core.world.collision.AABB;

import java.util.List;

public sealed interface BlockShapeSetting {

    record Vanilla(String state) implements BlockShapeSetting {
    }

    record Boxes(List<AABB> boxes) implements BlockShapeSetting {
    }

    static BlockShapeSetting fromConfig(ConfigValue value) {
        if (value.value() instanceof String text && (text.indexOf(',') < 0 || text.indexOf('[') >= 0)) {
            BlockStateWrapper state = CraftEngine.instance().blockManager().createVanillaBlockState(text);
            if (state == null || state.isCustom()) {
                throw new KnownResourceException(ConfigConstants.PARSE_BLOCK_STATE_FAILED, value.path(), text);
            }
            return new Vanilla(text);
        }
        boolean multiple = value.value() instanceof List<?> list && (list.isEmpty() || list.getFirst() instanceof List<?> || (list.getFirst() instanceof String first && first.indexOf(',') >= 0));
        return new Boxes(multiple ? value.getAsList(ConfigValue::getAsAABB) : List.of(value.getAsAABB()));
    }
}
