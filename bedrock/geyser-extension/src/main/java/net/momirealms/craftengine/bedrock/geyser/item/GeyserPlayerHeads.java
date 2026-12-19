package net.momirealms.craftengine.bedrock.geyser.item;

import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.mcprotocollib.auth.GameProfile;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.ResolvableProfile;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public final class GeyserPlayerHeads {
    static final String PLAYER_HEAD = "minecraft:player_head";
    static final String VIEWER_HEAD = "ce:viewer_head";

    private GeyserPlayerHeads() {
    }

    public static boolean isHead(String identifier) {
        return PLAYER_HEAD.equals(identifier) || isCustomSkull(identifier);
    }

    static boolean isCustomSkull(String identifier) {
        return identifier.startsWith("geyser_custom:player_skull_");
    }

    static boolean hasId(@Nullable UUID id) {
        return id != null && (id.getMostSignificantBits() != 0 || id.getLeastSignificantBits() != 0);
    }

    static boolean isViewer(GeyserSession session, @Nullable ResolvableProfile profile) {
        if (profile == null) {
            return false;
        }
        GameProfile owner = profile.getProfile();
        UUID id = owner.getId();
        if (hasId(id)) {
            return id.equals(session.javaUuid());
        }
        return owner.getName() != null && owner.getName().equalsIgnoreCase(session.javaUsername());
    }
}
