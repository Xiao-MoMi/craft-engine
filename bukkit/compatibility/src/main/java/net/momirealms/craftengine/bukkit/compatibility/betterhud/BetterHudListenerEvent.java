package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.update.UpdateEvent;
import kr.toxicity.hud.api.update.UpdateReason;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

final class BetterHudListenerEvent implements UpdateEvent {
    private final UUID key = UUID.randomUUID();

    @Override
    @NotNull
    public UpdateReason getType() {
        return UpdateReason.EMPTY;
    }

    @Override
    @NotNull
    public Object getKey() {
        return this.key;
    }
}
