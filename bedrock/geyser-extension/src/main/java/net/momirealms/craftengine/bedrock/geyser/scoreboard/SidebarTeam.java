package net.momirealms.craftengine.bedrock.geyser.scoreboard;

import net.momirealms.craftengine.bedrock.geyser.proxy.scoreboard.TeamPacketProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.*;
import net.momirealms.craftengine.bedrock.geyser.text.GeyserTextParts;
import org.geysermc.geyser.text.ChatColor;
import org.geysermc.mcprotocollib.protocol.data.game.scoreboard.TeamColor;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.scoreboard.ClientboundSetPlayerTeamPacket;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

final class SidebarTeam {
    private final Object prefix;
    private final Object suffix;
    private final TeamColor color;
    private Text cached;

    private SidebarTeam(Object prefix, Object suffix, @Nullable TeamColor color) {
        this.prefix = prefix;
        this.suffix = suffix;
        this.color = color;
    }

    static SidebarTeam from(ClientboundSetPlayerTeamPacket packet, @Nullable SidebarTeam previous) {
        Object prefix = TeamPacketProxy.INSTANCE.prefix(packet);
        Object suffix = TeamPacketProxy.INSTANCE.suffix(packet);
        TeamColor color = packet.getColor();
        if (previous != null && previous.color == color && Objects.equals(previous.prefix, prefix) && Objects.equals(previous.suffix, suffix)) {
            return previous;
        }
        return new SidebarTeam(prefix, suffix, color);
    }

    Text text(String locale) {
        if (this.cached != null && Objects.equals(this.cached.locale, locale)) {
            return this.cached;
        }
        int rgb = 0xffffff;
        String legacy = "";
        if (this.color != null) {
            legacy = ChatColor.chatColorFor(this.color);
            Object colored = LegacyComponentSerializerProxy.INSTANCE.deserialize(MessageTranslatorProxy.INSTANCE.bedrockSerializer(), legacy + "x");
            Object own = AdventureStyleProxy.INSTANCE.color(AdventureComponentProxy.INSTANCE.style(colored));
            if (own != null) {
                rgb = AdventureTextColorProxy.INSTANCE.value(own);
            }
        }
        int prefixLength = legacy.length() * 2 + MessageTranslatorProxy.INSTANCE.convertMessageRaw(this.prefix, locale).length() + ChatColor.RESET.length();
        Text text = new Text(this.prefix, this.suffix, rgb, prefixLength, locale);
        // 语言文件可能异步加载，包含翻译的组件需要在下一次更新时重新排版。
        if (!GeyserTextParts.isTranslatable(this.prefix) && !GeyserTextParts.isTranslatable(this.suffix)) {
            this.cached = text;
        }
        return text;
    }

    record Text(Object prefix, Object suffix, int color, int prefixLength, String locale) {
    }
}
