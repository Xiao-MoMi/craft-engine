package net.momirealms.craftengine.core.pack.bedrock.item.plan;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.ItemBuildContext;
import net.momirealms.craftengine.core.item.ItemDefinition;
import net.momirealms.craftengine.core.item.network.ItemPacketSource;
import net.momirealms.craftengine.core.pack.ExternalItemModel;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModelResources;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

public final class ItemRegistrationPlanGenerator {

    private ItemRegistrationPlanGenerator() {
    }

    public static ItemRegistrationPlan generate(JavaModelResources resources,
                                                Collection<ItemDefinition> items,
                                                List<Key> vanillaItems,
                                                ItemBehaviorReader behaviorReader,
                                                ItemRegistrationReader registrationReader,
                                                Map<String, List<ExternalItemModel>> externalModels,
                                                Function<Key, Item> itemFactory,
                                                @Nullable Predicate<Key> excluded) throws IOException {
        Function<Key, ItemModelDefinitionBinding> definitions = ItemModelBindingCompiler.lazy(resources.pack());
        ItemBindingResolver resolver = new ItemBindingResolver(definitions, behaviorReader, registrationReader);

        // 保一下注册顺序
        List<ItemDefinition> orderedItems = new ObjectArrayList<>(items);
        if (excluded != null) {
            orderedItems.removeIf(item -> excluded.test(item.id()));
        }
        List<ResolvedItemBinding> entries = new ObjectArrayList<>(orderedItems.size());
        orderedItems.sort(Comparator.comparing(item -> item.id().asString()));

        for (int i = 0, size = orderedItems.size(); i < size; i++) {
            ItemDefinition definition = orderedItems.get(i);
            try {
                Item item = definition.buildItem(ItemBuildContext.empty());
                ResolvedItemBinding binding = resolver.resolve(item, null, ItemPacketSource.GENERIC);
                if (binding.itemModel() == null || binding.definition() == null) {
                    continue;
                }
                entries.add(binding);
            } catch (RuntimeException exception) {
                TranslationManager.warn("resource_pack.bedrock.item.binding", definition.id().asString(), definition.material().asString(), exception.toString());
            }
        }
        if (externalModels.isEmpty() && vanillaItems.isEmpty()) {
            return new ItemRegistrationPlan(entries, List.of(), Map.of(), resources.textures().playerHeadSkins().hashes());
        }
        ItemRegistrationIndex index = new ItemRegistrationIndex(entries);
        Map<Key, Set<Key>> entityModels = ExternalItemModelBindings.append(
                entries,
                index,
                definitions,
                externalModels,
                itemFactory,
                behaviorReader,
                registrationReader,
                excluded
        );
        List<ResolvedItemBinding> overrides = VanillaItemOverrides.plan(vanillaItems, itemFactory, resolver, resources, index, excluded);
        return new ItemRegistrationPlan(entries, overrides, entityModels, resources.textures().playerHeadSkins().hashes(), index.exclusiveBoneItems(entityModels));
    }
}
