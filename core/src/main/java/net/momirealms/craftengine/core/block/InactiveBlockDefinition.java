package net.momirealms.craftengine.core.block;

import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.registry.Holder;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.EndTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class InactiveBlockDefinition extends AbstractBlockDefinition {
    private final Map<Tag, ImmutableBlockState> cachedData = new ConcurrentHashMap<>();
    private final Key vanillaBlockId;

    public InactiveBlockDefinition(Holder.Reference<BlockDefinition> holder) {
        this(holder, null);
    }

    public InactiveBlockDefinition(Holder.Reference<BlockDefinition> holder, @Nullable Key vanillaBlockId) {
        super(holder, new BlockStateVariantProvider(holder, ImmutableBlockState::new, Map.of()), Map.of(), null);
        this.vanillaBlockId = vanillaBlockId;
    }

    @Override
    public ImmutableBlockState getBlockState(@Nullable CompoundTag nbt) {
        return this.cachedData.computeIfAbsent(nbt == null ? EndTag.INSTANCE : nbt, k -> {
            ImmutableBlockState state = new ImmutableBlockState(super.holder, super.variantProvider, new Reference2ObjectArrayMap<>());
            state.setNbtToSave(state.toNbtToSave(nbt));
            state.setBehavior(CraftEngine.instance().blockManager().getEmptyBlockBehavior());
            if (this.vanillaBlockId != null) {
                BlockStateWrapper vanillaBlockState = CraftEngine.instance().blockManager().createVanillaBlockState(this.vanillaBlockId.asString());
                if (vanillaBlockState != null) {
                    state.setCustomBlockState(nbt == null ? vanillaBlockState : vanillaBlockState.withProperties(nbt));
                }
            }
            return state;
        });
    }
}
