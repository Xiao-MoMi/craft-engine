package net.momirealms.craftengine.bedrock.geyser.item;

import com.google.common.collect.MultimapBuilder;
import com.google.common.collect.SortedSetMultimap;
import net.momirealms.craftengine.bedrock.geyser.item.predicate.GeyserItemPredicates;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.proxy.registry.type.ItemMappingsProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.session.GeyserSessionProxy;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.geysermc.geyser.api.item.custom.v2.CustomItemBedrockOptions;
import org.geysermc.geyser.api.item.custom.v2.CustomItemDefinition;
import org.geysermc.geyser.api.item.custom.v2.component.ItemDataComponentMap;
import org.geysermc.geyser.api.predicate.MinecraftPredicate;
import org.geysermc.geyser.api.predicate.PredicateStrategy;
import org.geysermc.geyser.api.predicate.context.item.ItemPredicateContext;
import org.geysermc.geyser.api.util.Identifier;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.geyser.item.GeyserCustomMappingData;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.registry.type.ItemMapping;
import org.geysermc.geyser.registry.type.ItemMappings;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.item.CustomItemTranslator;
import org.geysermc.geyser.translator.item.ItemTranslator;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.ResolvableProfile;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponent;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.HEAD_MODEL;

public final class GeyserItemRuntime {
    private final GeyserSession session;
    private final Set<String> selectedItems;
    private final Set<Object> selectedModels;
    private boolean selected;
    private final ItemMappings originalMappings;
    private ItemMappings boundMappings;
    private GeyserSelectedItemHandler selectedHandler;
    private final Map<String, GeyserItemTints> tintSources;
    private final GeyserHeadItemViews heads;

    private GeyserItemRuntime(GeyserSession session, Set<String> selectedItems, Map<String, GeyserItemTints> tintSources, GeyserItemBindingPlan.Bindings bindings) {
        this.session = session;
        this.originalMappings = session.getItemMappings();
        this.selectedItems = selectedItems;
        this.tintSources = tintSources;
        this.heads = bindings.heads();
        this.selectedModels = bindings.selectedModels();
    }

    static GeyserItemRuntime install(GeyserPlayer player, GeyserItemBindingPlan plan) {
        GeyserSession session = player.session();
        GeyserItemBindingPlan.Bindings bindings = plan.forMappings(session.getItemMappings(), Registries.ITEMS.forVersion(session.protocolVersion()));
        GeyserItemRuntime runtime = new GeyserItemRuntime(session, plan.selected, plan.tints, bindings);
        try {
            if (bindings.affected().length != 0) {
                runtime.boundMappings = runtime.bindMappings(runtime.originalMappings, bindings.affected(), bindings.contextual());
                session.setItemMappings(runtime.boundMappings);
            }
            runtime.selectedHandler = GeyserSelectedItemHandler.install(player, runtime, plan.usesDimension);
            return runtime;
        } catch (RuntimeException | Error failure) {
            try {
                runtime.restoreMappings();
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    public GeyserSelectedItemHandler selectedHandler() {
        return this.selectedHandler;
    }

    public void close() {
        try {
            this.selectedHandler.close();
        } finally {
            this.restoreMappings();
        }
    }

    private void restoreMappings() {
        if (this.boundMappings != null && this.session.getItemMappings() == this.boundMappings) {
            this.session.setItemMappings(this.originalMappings);
        }
    }

    private ItemMappings bindMappings(ItemMappings original, int[] affected, Set<CustomItemDefinition> contextual) {
        ItemMapping[] items = original.getItems().clone();
        Supplier<String> dimension = this::dimension;
        BooleanSupplier selection = () -> this.selected;
        for (int index : affected) {
            ItemMapping item = items[index];
            items[index] = this.bind(item, item.getCustomItemDefinitions(), contextual, dimension, selection);
        }
        return ItemMappingsProxy.INSTANCE.copy(original, items);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private <K> ItemMapping bind(ItemMapping item, SortedSetMultimap<K, GeyserCustomMappingData> source, Set<CustomItemDefinition> contextual, Supplier<String> dimension, BooleanSupplier selection) {
        SortedSetMultimap<K, GeyserCustomMappingData> mappings = MultimapBuilder.hashKeys().treeSetValues(source.valueComparator()).build();
        for (Map.Entry<K, GeyserCustomMappingData> entry : source.entries()) {
            GeyserCustomMappingData mapping = entry.getValue();
            CustomItemDefinition definition = mapping.definition();
            if (contextual.contains(definition)) {
                List<MinecraftPredicate<? super ItemPredicateContext>> predicates = new ArrayList<>(definition.predicates().size());
                for (MinecraftPredicate<? super ItemPredicateContext> predicate : definition.predicates()) {
                    predicates.add(GeyserItemPredicates.bind(predicate, dimension, selection));
                }
                CustomItemDefinition bound = new SessionDefinition(
                        definition.bedrockIdentifier(),
                        definition.displayName(),
                        definition.model(),
                        definition.icon(),
                        List.copyOf(predicates),
                        definition.predicateStrategy(),
                        definition.priority(),
                        definition.bedrockOptions(),
                        definition.components(),
                        definition.removedComponents()
                );
                mapping = new GeyserCustomMappingData(bound, mapping.itemDefinition(), mapping.integerId());
            }
            mappings.put(entry.getKey(), mapping);
        }
        // 模型键可能已被平台重定位；保留原键，不能在扩展内重新创建 Adventure Key。
        return ItemMapping.builder()
                .bedrockIdentifier(item.getBedrockIdentifier()).bedrockDefinition(item.getBedrockDefinition())
                .bedrockData(item.getBedrockData()).bedrockBlockDefinition(item.getBedrockBlockDefinition())
                .translationString(item.getTranslationString()).javaItem(item.getJavaItem())
                .containsV1Mappings(item.isContainsV1Mappings()).customItemDefinitions((SortedSetMultimap) mappings).build();
    }

    String dimension() {
        Object world = GeyserSessionProxy.INSTANCE.worldName(this.session);
        return world == null ? null : world.toString();
    }

    boolean needsSelectionRefresh(GeyserItemStack stack) {
        if (stack.isEmpty() || this.selectedModels.isEmpty()) {
            return false;
        }
        Object model = stack.getComponent(DataComponentTypes.ITEM_MODEL);
        return model != null && (this.selectedModels.contains(model) || stack.getMapping(this.session).isContainsV1Mappings());
    }

    boolean hasTints() {
        return !this.tintSources.isEmpty();
    }

    GeyserItemTints tints(ItemData item) {
        return this.tintSources.getOrDefault(item.getDefinition().getIdentifier(), GeyserItemTints.DEFAULT);
    }

    GeyserItemTints tints(GeyserItemStack stack, boolean selected) {
        if (this.tintSources.isEmpty() || stack.isEmpty()) {
            return GeyserItemTints.DEFAULT;
        }
        ItemMapping mapping = stack.getMapping(this.session);
        if (mapping.getCustomItemDefinitions() == null) {
            return GeyserItemTints.DEFAULT;
        }
        ItemDefinition definition = this.match(stack, stack.getAllComponents(), mapping, selected);
        return definition == null ? GeyserItemTints.DEFAULT : this.tintSources.getOrDefault(definition.getIdentifier(), GeyserItemTints.DEFAULT);
    }

    @Nullable
    ItemDefinition headModel(GeyserItemStack stack, @Nullable DataComponents components, boolean selected) {
        ItemDefinition direct = this.heads.directModel(stack);
        if (direct != null) {
            return direct;
        }
        DataComponents data = components == null ? stack.getAllComponents() : components;
        return GeyserWorldItemViews.inView(HEAD_MODEL, () -> this.match(stack, data, stack.getMapping(this.session), selected));
    }

    @Nullable
    public String displayHeadModel(GeyserItemStack stack) {
        ItemDefinition model = this.headModel(stack, null, false);
        return model != null && this.heads.isDisplayHead(model.getIdentifier()) ? model.getIdentifier() : null;
    }

    public int displayHeadSkin(GeyserPlayer player, String id, GeyserItemStack stack) {
        return this.heads.displaySkin(player, id, stack.getComponent(DataComponentTypes.PROFILE));
    }

    GeyserHeadItemViews heads() {
        return this.heads;
    }

    @Nullable
    ItemStack entityHead(GeyserPlayer player, ItemStack item) {
        if (!this.heads.hasWorldHeads()) {
            return null;
        }
        DataComponents patch = item.getDataComponentsPatch();
        ResolvableProfile profile = patch == null ? null : patch.get(DataComponentTypes.PROFILE);
        if (profile == null) {
            return null;
        }
        GeyserItemStack stack = GeyserItemStack.from(this.session, item);
        ItemDefinition original = CustomItemTranslator.getCustomItem(this.session, stack.getAmount(), stack.getAllComponents(), stack.getMapping(this.session));
        if (original == null || !this.heads.isWorldHead(original.getIdentifier())) {
            return null;
        }
        DataComponent<?, ?> key = this.heads.worldKey(player, original.getIdentifier(), profile);
        if (key == null) {
            return null;
        }
        GeyserItemStack copy = stack.copy();
        copy.getOrCreateComponents().getDataComponents().put(DataComponentTypes.ITEM_MODEL, key);
        return copy.getItemStack();
    }

    @Nullable
    private ItemDefinition match(GeyserItemStack stack, DataComponents components, ItemMapping mapping, boolean selected) {
        boolean previous = this.selected;
        this.selected = selected;
        try {
            return CustomItemTranslator.getCustomItem(this.session, stack.getAmount(), components, mapping);
        } finally {
            this.selected = previous;
        }
    }

    boolean hasSelected(ItemData item) {
        return this.selectedItems.contains(item.getDefinition().getIdentifier());
    }

    ItemDefinition transactionDefinition(GeyserItemStack stack, ItemDefinition original) {
        if (!GeyserPlayerHeads.isHead(original.getIdentifier())) {
            return original;
        }
        ResolvableProfile profile = stack.getComponent(DataComponentTypes.PROFILE);
        if (profile == null || !profile.isDynamic()) {
            return original;
        }
        // 发包后 Geyser 可能刚解析出皮肤，事务校验以当前槽位的原生定义为准。
        ItemDefinition current = ItemTranslator.getBedrockItemDefinition(this.session, stack);
        return GeyserPlayerHeads.isHead(current.getIdentifier()) ? current : original;
    }

    ItemData selected(GeyserItemStack item) {
        // 只在当前连接的事件循环内临时切换上下文，其余翻译仍以 selected=false 执行。
        this.selected = true;
        try {
            return item.getItemData(this.session);
        } finally {
            this.selected = false;
        }
    }

    private record SessionDefinition(
            Identifier bedrockIdentifier,
            String displayName,
            Identifier model,
            String icon,
            List<MinecraftPredicate<? super ItemPredicateContext>> predicates,
            PredicateStrategy predicateStrategy,
            int priority,
            CustomItemBedrockOptions bedrockOptions,
            ItemDataComponentMap components,
            List<Identifier> removedComponents
    ) implements CustomItemDefinition {
    }
}
