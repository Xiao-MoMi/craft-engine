package net.momirealms.craftengine.core.pack.bedrock.item.plan;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.network.ItemPacketSource;
import net.momirealms.craftengine.core.pack.ExternalItemModel;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

final class ExternalItemModelBindings {

    private ExternalItemModelBindings() {
    }

    static Map<Key, Set<Key>> append(
            List<ResolvedItemBinding> entries,
            ItemRegistrationIndex index,
            Function<Key, ItemModelDefinitionBinding> definitions,
            Map<String, List<ExternalItemModel>> contributions,
            Function<Key, Item> itemFactory,
            ItemBehaviorReader behaviorReader,
            ItemRegistrationReader registrationReader,
            @Nullable Predicate<Key> excluded
    ) throws IOException {
        if (contributions.isEmpty()) {
            return Map.of();
        }
        Map<ExternalItemModel, Sources> ordered = new TreeMap<>(Comparator
                .comparing((ExternalItemModel model) -> model.baseItem().asString())
                .thenComparing(model -> model.itemModel().asString()));
        Map<Key, Set<Key>> entityModels = new HashMap<>();
        new TreeMap<>(contributions).forEach((plugin, models) -> {
            for (ExternalItemModel model : models) {
                ordered.computeIfAbsent(model, ignored -> new Sources(plugin)).add(plugin, model.entityModel());
            }
        });
        for (Map.Entry<ExternalItemModel, Sources> entry : ordered.entrySet()) {
            ExternalItemModel model = entry.getKey();
            Sources sources = entry.getValue();
            try {
                Key id = null;
                if (excluded != null) {
                    id = externalId(model);
                    if (excluded.test(id)) {
                        continue;
                    }
                }
                Item item = itemFactory.apply(model.baseItem());
                if (item == null || !item.vanillaId().equals(model.baseItem())) {
                    throw new IllegalArgumentException("Unknown vanilla base item: " + model.baseItem());
                }
                item.itemModel(model.itemModel().asString());
                Item clientItem = item.copy().toClientSide(null, ItemPacketSource.GENERIC);
                Key clientModel = clientItem.itemModel().map(Key::of).orElse(null);
                if (clientModel == null) {
                    continue;
                }
                Key existing = index.reuse(clientItem.vanillaId(), clientModel, sources.entityOnly);
                if (existing != null) {
                    if (!sources.owners.isEmpty()) {
                        entityModels.computeIfAbsent(existing, ignored -> new LinkedHashSet<>()).addAll(sources.owners);
                    }
                    continue;
                }
                ItemModelDefinitionBinding definition = definitions.apply(clientModel);
                if (definition == null) {
                    throw new IllegalArgumentException("Missing item definition assets/" + clientModel.namespace() + "/items/" + clientModel.value() + ".json in the merged Java resource pack");
                }
                ItemBehaviorDescription behavior = behaviorReader.read(item, clientItem);
                ItemRegistrationProperties properties = registrationReader.read(clientItem, behavior);
                if (id == null) {
                    id = externalId(model);
                }
                ResolvedItemBinding binding = new ResolvedItemBinding(
                        id,
                        clientItem.vanillaId(),
                        clientModel,
                        definition,
                        behavior,
                        properties,
                        false
                );
                if (!index.add(binding, sources.entityOnly)) {
                    throw new IllegalArgumentException("Conflicting generated identifier: " + binding.bedrockId());
                }
                entries.add(binding);
                if (!sources.owners.isEmpty()) {
                    entityModels.put(binding.bedrockId(), sources.owners);
                }
            } catch (RuntimeException exception) {
                throw new IOException("Failed to register external item model from " + sources.plugin + ": " + model.baseItem() + " + " + model.itemModel() + ": " + exception.getMessage(), exception);
            }
        }
        return entityModels;
    }

    private static Key externalId(ExternalItemModel model) {
        String identity = model.baseItem().asString() + '\n' + model.itemModel().asString();
        return Key.of("external", UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)).toString());
    }

    private static final class Sources {
        private final String plugin;
        private final Set<Key> owners = new LinkedHashSet<>();
        private boolean entityOnly = true;

        private Sources(String plugin) {
            this.plugin = plugin;
        }

        private void add(String plugin, @Nullable Key owner) {
            if (owner == null) {
                this.entityOnly = false;
                return;
            }
            this.owners.add(owner);
            this.entityOnly &= switch (plugin) {
                case "ModelEngine" -> owner.namespace().equals("modelengine");
                case "BetterModel" -> owner.namespace().equals("bettermodel");
                default -> false;
            };
        }
    }
}
