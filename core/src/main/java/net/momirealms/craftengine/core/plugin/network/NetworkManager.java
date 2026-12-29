package net.momirealms.craftengine.core.plugin.network;

import com.google.gson.JsonElement;
import io.netty.channel.Channel;
import io.netty.channel.ChannelPipeline;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.Manageable;
import net.momirealms.craftengine.core.plugin.text.component.ComponentProvider;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

public interface NetworkManager extends Manageable {

    void setUser(Channel channel, NetWorkUser user);

    NetWorkUser getUser(Channel channel);

    NetWorkUser removeUser(Channel channel);

    Channel getChannel(Player player);

    @Nullable
    Player getOnlineUser(UUID uuid);

    int remapBlockState(int stateId, boolean enableMod);

    Player[] onlineUsers();

    void simulatePacket(@NotNull NetWorkUser player, Object packet);

    boolean hasNetworkTag(String text);

    Map<String, ComponentProvider> matchNetworkTags(String text);

    Map<String, ComponentProvider> matchNetworkTags(JsonElement json);

    Map<String, ComponentProvider> matchNetworkTags(Tag nbt);

    default IllegalCharacterProcessResult processIllegalCharacters(String raw) {
        return processIllegalCharacters(raw, '*');
    }

    default String filterNetworkTags(String raw, char replacement) {
        for (String tag : this.matchNetworkTags(raw).keySet()) {
            raw = raw.replace(tag, String.valueOf(replacement));
        }
        return raw;
    }

    IllegalCharacterProcessResult processIllegalCharacters(String raw, char replacement);

    void setServerPortHost(Consumer<ChannelPipeline> pipeline);
}
