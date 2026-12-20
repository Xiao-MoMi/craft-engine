package net.momirealms.craftengine.bedrock.geyser.block;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserItemManager;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import net.momirealms.craftengine.bedrock.geyser.pack.GeyserHeadModels;
import net.momirealms.craftengine.bedrock.geyser.pack.GeyserRegistrationPlan;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineCustomBlocksEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.NAME;

public final class GeyserBlockManager {
    private final GeyserWorldBlocks worldBlocks = new GeyserWorldBlocks();
    private final Map<String, String> displayBlocks = new HashMap<>();
    private final Set<String> blockItems = new HashSet<>();
    private Set<String> placementItems = Set.of();

    public Map<String, String> displayBlocks() {
        return this.displayBlocks;
    }

    public void clearBlockItems() {
        this.blockItems.clear();
    }

    public void registerBlockItem(String identifier) {
        this.blockItems.add(identifier);
    }

    public void registerBlocks(@Nullable GeyserRegistrationPlan plan, GeyserDefineCustomBlocksEvent event, GeyserHeadModels heads) {
        this.displayBlocks.clear();
        this.worldBlocks.clearPending();
        if (plan == null) {
            return;
        }
        this.worldBlocks.stateMappings(plan.stateMappings());
        plan.forEachEntry((value, vanillaOverride) -> {
            String name = "?";
            try {
                JsonObject display = value.getAsJsonObject();
                name = display.get(NAME).getAsString();
                if (this.displayBlocks.containsKey(name)) {
                    return;
                }
                GeyserWorldBlocks.Definition definition = !vanillaOverride && display.has("java_state")
                        ? GeyserWorldBlocks.Definition.read(display) : null;
                String identifier = GeyserBlockRegistrationAdapter.registerBlock(display, event, vanillaOverride);
                this.displayBlocks.put(name, identifier);
                heads.register(display, head -> this.displayBlocks.put(head.get(NAME).getAsString(), GeyserBlockRegistrationAdapter.registerBlock(head, event, false)));
                if (definition != null) {
                    this.worldBlocks.add(definition);
                }
            } catch (RuntimeException exception) {
                GeyserTranslationManager.error("block.register_failed", exception, name);
            }
        });
    }

    public void init() {
        this.worldBlocks.install();
        this.placementItems = Set.copyOf(this.blockItems);
    }

    public GeyserWorldBlocks worldBlocks() {
        return this.worldBlocks;
    }

    public GeyserBlockPlacementHandler initPlayer(GeyserPlayer player, GeyserItemManager items) {
        if (!this.worldBlocks.isEmpty() || items.hasRegisteredItems()) {
            player.blockBreakHandler(new GeyserBlockBreakHandler(player.session(), this.worldBlocks, items));
        }
        return this.placementItems.isEmpty() ? null : new GeyserBlockPlacementHandler(player.session(), this.placementItems);
    }

    public void unload() {
        this.worldBlocks.uninstall();
        this.displayBlocks.clear();
        this.blockItems.clear();
        this.placementItems = Set.of();
    }
}
