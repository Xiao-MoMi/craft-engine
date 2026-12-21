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

    static Map<Key, Set<Key>> append(List<ResolvedItemBinding> entries,
                                     ItemRegistrationIndex index,
                                     Function<Key, ItemModelDefinitionBinding> definitions,
                                     Map<String, List<ExternalItemModel>> contributions,
                                     Function<Key, Item> itemFactory,
                                     ItemBehaviorReader behaviorReader,
                                     ItemRegistrationReader registrationReader, @Nullable Predicate<Key> excluded) throws IOException {
        if (contributions.isEmpty()) {
            return Map.of();
        }
        TreeMap<ExternalItemModel, String> ordered = new TreeMap<>(Comparator
                .comparing((ExternalItemModel model) -> model.baseItem().asString())
                .thenComparing(model -> model.itemModel().asString()));
        Map<ExternalItemModel, Set<Key>> owners = new TreeMap<>(ordered.comparator());
        Map<Key, Set<Key>> entityModels = new HashMap<>();
        new TreeMap<>(contributions).forEach((owner, models) -> {
            for (ExternalItemModel model : models) {
                ordered.putIfAbsent(model, owner);
                if (model.entityModel() != null) {
                    owners.computeIfAbsent(model, ignored -> new LinkedHashSet<>()).add(model.entityModel());
                }
            }
        });
        for (Map.Entry<ExternalItemModel, String> entry : ordered.entrySet()) {
            ExternalItemModel model = entry.getKey();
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
                Key existing = index.identifier(clientItem.vanillaId(), clientModel);
                if (existing != null) {
                    if (owners.containsKey(model)) {
                        entityModels.computeIfAbsent(existing, ignored -> new LinkedHashSet<>()).addAll(owners.get(model));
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
                if (!index.add(binding)) {
                    throw new IllegalArgumentException("Conflicting generated identifier: " + binding.bedrockId());
                }
                entries.add(binding);
                if (owners.containsKey(model)) {
                    entityModels.put(binding.bedrockId(), new LinkedHashSet<>(owners.get(model)));
                }
            } catch (RuntimeException exception) {
                throw new IOException("Failed to register external item model from " + entry.getValue() + ": " + model.baseItem() + " + " + model.itemModel() + ": " + exception.getMessage(), exception);
            }
        }
        return entityModels;
    }

    private static Key externalId(ExternalItemModel model) {
        String identity = model.baseItem().asString() + '\n' + model.itemModel().asString();
        return Key.of("external", UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)).toString());
    }
}
