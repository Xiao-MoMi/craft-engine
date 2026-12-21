package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.BetterHudAPI;
import kr.toxicity.hud.api.configuration.HudComponentSupplier;
import kr.toxicity.hud.api.configuration.HudObject;
import kr.toxicity.hud.api.player.HudPlayer;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudRenderEntry.Definition;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.compatibility.BetterHudProvider;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;

import java.util.HashMap;
import java.util.Map;

public final class BetterHudRenderSession implements BetterHudProvider.Renderer {
    private final Map<HudObject.Identifier, Definition> definitions;
    private final PluginLogger logger;
    private final Map<HudObject.Identifier, BetterHudRenderEntry> entries = new HashMap<>();
    private final BetterHudPointers pointers;
    private BetterHudPointers.Snapshot snapshot;

    BetterHudRenderSession(Map<HudObject.Identifier, Definition> definitions, PluginLogger logger, BetterHudPointers pointers) {
        this.pointers = pointers;
        this.definitions = definitions;
        this.logger = logger;
    }

    BetterHudPointers.Snapshot pointers() {
        if (this.snapshot == null) {
            this.snapshot = this.pointers.newSnapshot();
        }
        return this.snapshot;
    }

    @Override
    public void render(Player viewer, BetterHudFrame frame) {
        HudPlayer player = BetterHudAPI.inst().getPlayerManager().getHudPlayer(viewer.uuid());
        if (player == null || !player.isHudEnabled()) {
            this.entries.clear();
            this.snapshot = null;
            return;
        }
        Map<HudObject.Identifier, HudComponentSupplier<?>> active = player.getHudObjects();
        long tick = player.getTick();
        int seen = 0;
        for (HudObject.Identifier identifier : active.keySet()) {
            BetterHudRenderEntry entry = this.entries.get(identifier);
            if (entry == null) {
                Definition definition = this.definitions.get(identifier);
                if (definition == null) {
                    continue;
                }
                entry = definition.create(this);
                this.entries.put(identifier, entry);
            }
            try {
                entry.render(viewer, player, tick, frame, this.logger);
                seen++;
            } catch (RuntimeException failure) {
                this.entries.remove(identifier);
                this.definitions.get(identifier).diagnostic().report(this.logger, failure);
            }
        }
        if (this.entries.size() != seen) {
            this.entries.keySet().removeIf(key -> !active.containsKey(key));
        }
    }
}
