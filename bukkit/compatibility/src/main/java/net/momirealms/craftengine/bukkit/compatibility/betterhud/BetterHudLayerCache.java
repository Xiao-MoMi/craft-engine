package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.player.HudPlayer;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.Content;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.Image;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.Layer;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.Position;

import java.util.UUID;

final class BetterHudLayerCache {
    long last = -1;
    private UUID target;
    Content content;
    String raw;
    int color;
    BetterHudImageStack stack;

    void update(Layer layer, HudPlayer player, long tick, boolean update) {
        Position position = layer.position();
        HudPlayer target = player;
        if (position.follow() != null) {
            target = position.follow().resolve(player);
            if (target == null) {
                this.reset();
                return;
            }
            UUID id = target.uuid();
            if (!id.equals(this.target)) {
                this.reset();
                this.target = id;
            }
        }
        if (this.last >= 0 && (!update || !BetterHudLayout.due(this.last, tick, position.interval()))) {
            return;
        }
        if (position.visible().test(target)) {
            this.content = layer.evaluate(player, target, tick, this);
        } else {
            this.raw = null;
            this.content = null;
            if (layer instanceof Image image && image.clearListener() && image.listener() != null) {
                image.listener().clear(player);
            }
        }
        this.last = tick;
    }

    void reset() {
        this.last = -1;
        this.target = null;
        this.raw = null;
        this.content = null;
    }
}
