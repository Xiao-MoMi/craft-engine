package net.momirealms.craftengine.bedrock.geyser.gui;

import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.CraftEngineGeyserExtension;
import net.momirealms.craftengine.bedrock.geyser.config.GeyserConfig;
import net.momirealms.craftengine.bedrock.geyser.network.GeyserJavaPackets;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.proxy.inventory.OpenScreenPacketProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureComponentProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureStyleProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureTextComponentProxy;
import net.momirealms.craftengine.bedrock.geyser.text.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.ContainerTitleCodec;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import org.geysermc.floodgate.util.UiProfile;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.protocol.data.game.inventory.ContainerType;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundOpenScreenPacket;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

public final class GeyserGuiMenus implements GeyserJavaPackets.Interceptor<ClientboundOpenScreenPacket> {
    private static final String DEFAULT_FONT = "minecraft:default";
    private final ContainerTitleLayout layout;
    private final Map<String, Integer> offsets;
    private final boolean defaultFontOffset;
    private final boolean pocketClassicMenus;

    public GeyserGuiMenus(ContainerTitleLayout layout, Map<String, Integer> offsets, boolean pocketClassicMenus) {
        this.layout = layout;
        this.offsets = offsets;
        this.defaultFontOffset = offsets.getOrDefault(DEFAULT_FONT, 0) != 0;
        this.pocketClassicMenus = pocketClassicMenus;
    }

    @Override
    public void translate(GeyserPlayer player, ClientboundOpenScreenPacket packet, PacketTranslator<ClientboundOpenScreenPacket> original) {
        if (player.clientPackLoaded()) {
            UiProfile profile = player.uiProfile();
            if (profile == UiProfile.CLASSIC || profile == UiProfile.POCKET) {
                packet = this.rewrite(packet, player.locale(), profile);
            }
        }
        original.translate(player.session(), packet);
    }

    public ClientboundOpenScreenPacket rewrite(ClientboundOpenScreenPacket packet, String locale, UiProfile profile) {
        String marker = markerFor(packet.getType());
        if (marker == null) {
            return packet;
        }
        try {
            boolean nativePocket = profile == UiProfile.POCKET && !this.pocketClassicMenus;
            Object originalTitle = OpenScreenPacketProxy.INSTANCE.title(packet);
            if (this.isPlainTitle(originalTitle, nativePocket)) {
                return packet;
            }
            if (nativePocket && !this.layout.hasMenuImagesOrShifts() && !GeyserTextParts.isTranslatable(originalTitle)) {
                return packet;
            }
            GeyserTextParts.MenuParts collector = new GeyserTextParts.MenuParts(this.layout);
            List<GuiTitlePart> parts = collector.collect(originalTitle, locale);
            if (parts == null) {
                return packet;
            }
            Object title = this.createTitle(
                    parts,
                    marker,
                    locale,
                    nativePocket,
                    collector,
                    packet.getType() == ContainerType.MERCHANT
            );
            return title == null ? packet : OpenScreenPacketProxy.INSTANCE.withTitle(packet, title);
        } catch (Throwable t) {
            if (GeyserConfig.debug()) {
                CraftEngineGeyserExtension.instance().logger().error("Failed to rewrite container title packet", t);
            }
            return packet;
        }
    }

    private boolean isPlainTitle(Object title, boolean nativePocket) {
        AdventureComponentProxy proxy = AdventureComponentProxy.INSTANCE;
        if (!AdventureTextComponentProxy.CLASS.isInstance(title) || !proxy.children(title).isEmpty() || proxy.font(title) != null) {
            return false;
        }
        if (!nativePocket && (this.defaultFontOffset || AdventureStyleProxy.INSTANCE.shadowColor(proxy.style(title)) != null)) {
            return false;
        }
        return !this.layout.hasMenuImageOrShift(DEFAULT_FONT, AdventureTextComponentProxy.INSTANCE.content(title));
    }

    @Nullable
    private static String markerFor(ContainerType type) {
        return switch (type) {
            case GENERIC_9X1 -> ContainerTitleCodec.chestMarker(1);
            case GENERIC_9X2 -> ContainerTitleCodec.chestMarker(2);
            case GENERIC_9X3, SHULKER_BOX -> ContainerTitleCodec.chestMarker(3);
            case GENERIC_9X4 -> ContainerTitleCodec.chestMarker(4);
            case GENERIC_9X5 -> ContainerTitleCodec.chestMarker(5);
            case GENERIC_9X6 -> ContainerTitleCodec.chestMarker(6);
            case GENERIC_3X3, CRAFTER_3X3, HOPPER, FURNACE, BLAST_FURNACE, SMOKER, BREWING_STAND, ENCHANTMENT, MERCHANT -> ContainerTitleCodec.NATIVE_MENU_MARKER;
            default -> null;
        };
    }

    @Nullable
    private Object createTitle(
            List<GuiTitlePart> parts,
            String marker,
            String locale,
            boolean nativePocket,
            GeyserTextParts.MenuParts collector,
            boolean merchant
    ) {
        if (!nativePocket) {
            ContainerTitleLayout.MeasuredLayout measured = this.layout.layoutMenu(parts, this.offsets);
            if (!measured.layers().isEmpty()) {
                String encoded = ContainerTitleCodec.positioned(marker, measured, false, runs -> collector.serializeLayer(runs, parts, locale));
                // 交易界面在绑定商人名之前会解析一次百分号。索引和正文使用还原后的字节偏移。
                return GeyserTextParts.resolvedText(merchant ? encoded.replace("%", "%%") : encoded);
            }
        }
        // 未解析参数中的 GLYPH 要先还原为普通子组件，才能由原有字体映射处理。
        return collector.needsMapping() || (nativePocket && this.layout.hasMenuImageOrShift(parts)) ? GeyserTextParts.nativeContainerTitle(parts, this.layout) : null;
    }
}
