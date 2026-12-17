package net.momirealms.craftengine.core.block;

import net.momirealms.craftengine.core.util.Key;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

public interface AutoStateGroup {

    Key key();

    List<String> ids();

    default String id() {
        return this.ids().getFirst();
    }

    Set<Key> blocks();

    Predicate<BlockStateWrapper> predicate();

    default boolean test(BlockStateWrapper state) {
        return this.blocks().contains(state.ownerId()) && this.predicate().test(state);
    }
}
