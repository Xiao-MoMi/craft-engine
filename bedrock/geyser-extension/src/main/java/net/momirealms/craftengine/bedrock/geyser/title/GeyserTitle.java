package net.momirealms.craftengine.bedrock.geyser.title;

import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.CraftEngineGeyserExtension;
import net.momirealms.craftengine.bedrock.geyser.config.GeyserConfig;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.proxy.network.SystemChatPacketProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.title.SetActionBarTextPacketProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.title.SetSubtitleTextPacketProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.title.SetTitleTextPacketProxy;
import net.momirealms.craftengine.bedrock.geyser.text.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.ContainerTitleCodec;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import org.cloudburstmc.protocol.bedrock.packet.SetTitlePacket;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundSystemChatPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetActionBarTextPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetSubtitleTextPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetTitleTextPacket;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

public final class GeyserTitle {
    private final ContainerTitleLayout layout;
    private final boolean forceJavaLayout;
    private final Map<String, Integer> offsets;

    public GeyserTitle(ContainerTitleLayout layout, boolean forceJavaLayout, Map<String, Integer> offsets) {
        this.layout = layout;
        this.forceJavaLayout = forceJavaLayout;
        this.offsets = offsets;
    }

    public void title(GeyserPlayer player, ClientboundSetTitleTextPacket packet, PacketTranslator<ClientboundSetTitleTextPacket> original) {
        if (player.clientPackLoaded()) {
            String text = this.rewrite(SetTitleTextPacketProxy.INSTANCE.text(packet), player.locale(), 4);
            if (text != null) {
                packet = SetTitleTextPacketProxy.INSTANCE.withText(packet, GeyserTextParts.resolvedText(text));
            }
        }
        original.translate(player.session(), packet);
    }

    public void subtitle(GeyserPlayer player, ClientboundSetSubtitleTextPacket packet, PacketTranslator<ClientboundSetSubtitleTextPacket> original) {
        if (player.clientPackLoaded()) {
            String text = this.rewrite(SetSubtitleTextPacketProxy.INSTANCE.text(packet), player.locale(), 2);
            if (text != null) {
                packet = SetSubtitleTextPacketProxy.INSTANCE.withText(packet, GeyserTextParts.resolvedText(text));
            }
        }
        original.translate(player.session(), packet);
    }

    public void actionBar(GeyserPlayer player, ClientboundSetActionBarTextPacket packet, PacketTranslator<ClientboundSetActionBarTextPacket> original) {
        if (this.sendActionBar(player, SetActionBarTextPacketProxy.INSTANCE.text(packet))) {
            return;
        }
        original.translate(player.session(), packet);
    }

    public void systemChat(GeyserPlayer player, ClientboundSystemChatPacket packet, PacketTranslator<ClientboundSystemChatPacket> original) {
        if (packet.isOverlay() && this.sendActionBar(player, SystemChatPacketProxy.INSTANCE.text(packet))) {
            return;
        }
        original.translate(player.session(), packet);
    }

    private boolean sendActionBar(GeyserPlayer player, Object component) {
        TitleSession session = player.titleSession();
        if (session == null) {
            return false;
        }
        String text = session.actionBar(this, component, player.locale());
        if (text == null) {
            return false;
        }
        // Geyser normally sends system chat overlays as jukebox popups. Both Java paths need the actionbar HUD factory.
        player.session().sendUpstreamPacket(TitleSession.packet(SetTitlePacket.Type.ACTIONBAR, text));
        return true;
    }

    @Nullable
    String rewrite(Object component, String locale, int imageScale) {
        try {
            boolean actionBar = imageScale == 1;
            List<GuiTitlePart> parts = GeyserTextParts.collectTitle(component, locale);
            if (parts == null) {
                return null;
            }
            ContainerTitleLayout.MeasuredLayout measured = this.layout.positioned(parts, this.offsets, !actionBar && this.forceJavaLayout);
            if (measured.layers().isEmpty()) {
                return null;
            }
            String marker = actionBar ? ContainerTitleCodec.ACTIONBAR_MARKER : ContainerTitleCodec.TITLE_MARKER;
            return ContainerTitleCodec.positioned(marker, measured, true, imageScale, runs -> GeyserTextParts.serializeLayer(runs, parts, locale));
        } catch (RuntimeException exception) {
            if (GeyserConfig.debug()) {
                CraftEngineGeyserExtension.instance().logger().error("Failed to lay out title", exception);
            }
            return null;
        }
    }
}
