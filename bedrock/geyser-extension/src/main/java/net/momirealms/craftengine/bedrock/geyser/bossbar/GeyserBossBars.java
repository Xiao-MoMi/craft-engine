package net.momirealms.craftengine.bedrock.geyser.bossbar;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.CraftEngineGeyserExtension;
import net.momirealms.craftengine.bedrock.geyser.config.GeyserConfig;
import net.momirealms.craftengine.bedrock.geyser.network.GeyserJavaPackets;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.proxy.network.BossEventPacketProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureComponentProxy;
import net.momirealms.craftengine.bedrock.geyser.title.BetterHudSession;
import net.momirealms.craftengine.bedrock.geyser.util.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.BossBarStyle;
import net.momirealms.craftengine.bedrock.text.BossBarTitleCodec;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.session.cache.BossBar;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarAction;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarColor;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarDivision;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundBossEventPacket;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class GeyserBossBars implements GeyserJavaPackets.Interceptor<ClientboundBossEventPacket> {
    private final String[][] markers = new String[BossBarColor.values().length][BossBarDivision.values().length];
    private final Map<BossBar, Title> titles = Collections.synchronizedMap(new WeakHashMap<>());
    private final ContainerTitleLayout layout;
    private final Map<String, Integer> fontBaselines;
    private final int baselineCount;
    private final boolean javaLayout;

    public GeyserBossBars(JsonObject styles, ContainerTitleLayout layout) {
        this.layout = layout;
        this.javaLayout = !styles.has("use_java_layout") || styles.get("use_java_layout").getAsBoolean();
        Map<String, Integer> baselines = new HashMap<>();
        int highest = 0;
        JsonObject mapping = styles.getAsJsonObject(BedrockPackLayout.BOSS_BAR_FONT_BASELINES);
        if (mapping != null) {
            for (Map.Entry<String, JsonElement> entry : mapping.entrySet()) {
                int id = entry.getValue().getAsInt();
                baselines.put(entry.getKey(), id);
                highest = Math.max(highest, id);
            }
        }
        this.fontBaselines = Map.copyOf(baselines);
        this.baselineCount = highest + 1;
        // 将封包里的颜色和分段枚举转换成资源包生成的键，例如 blue/notched_6
        for (BossBarColor color : BossBarColor.values()) {
            String name = switch (color) {
                case CYAN -> "blue";
                case LIME -> "green";
                default -> color.name().toLowerCase(Locale.ROOT);
            };
            for (BossBarDivision division : BossBarDivision.values()) {
                String overlay = division.name().toLowerCase(Locale.ROOT).replace("notches_", "notched_");
                JsonElement id = styles.get(name + "/" + overlay);
                if (id != null) {
                    this.markers[color.ordinal()][division.ordinal()] = BossBarStyle.marker(id.getAsInt());
                }
            }
        }
    }

    @Override
    public void translate(GeyserPlayer player, ClientboundBossEventPacket packet, PacketTranslator<ClientboundBossEventPacket> original) {
        GeyserSession session = player.session();
        BetterHudSession hud = player.bossBarFilter();
        if (hud != null) {
            packet = hud.filter(packet);
            if (packet == null) {
                return;
            }
            if (packet.getAction() == BossBarAction.ADD) {
                // 相同 UUID 再次 ADD 时，先移除旧的基岩实体，避免 Geyser 直接覆盖缓存后留下旧条。
                BossBar previous = session.getEntityCache().getBossBar(packet.getUuid());
                if (previous != null) {
                    this.titles.remove(previous);
                    original.translate(session, new ClientboundBossEventPacket(packet.getUuid()));
                }
            }
        }
        if (!this.javaLayout) {
            original.translate(session, packet);
            return;
        }
        switch (packet.getAction()) {
            case ADD -> {
                Title title = this.title(player, BossEventPacketProxy.INSTANCE.title(packet), this.marker(packet), null);
                // 原翻译器处理 ADD 时会创建 BossBar，随后才能从会话缓存中取到它。
                original.translate(session, title.apply(packet));
                BossBar bar = session.getEntityCache().getBossBar(packet.getUuid());
                if (bar != null) {
                    this.titles.put(bar, title);
                }
            }
            case UPDATE_STYLE, UPDATE_TITLE -> {
                BossBar bar = session.getEntityCache().getBossBar(packet.getUuid());
                Title previous = this.titles.get(bar);
                if (previous == null) {
                    original.translate(session, packet);
                    return;
                }
                if (packet.getAction() == BossBarAction.UPDATE_TITLE) {
                    // 这次只改标题，沿用当前的样式标记
                    Title title = this.title(player, BossEventPacketProxy.INSTANCE.title(packet), previous.marker(), previous);
                    if (title != previous) {
                        this.titles.put(bar, title);
                    }
                    original.translate(session, title.apply(packet));
                } else {
                    original.translate(session, packet);
                    String marker = this.marker(packet);
                    if (!Objects.equals(marker, previous.marker())) {
                        // 样式更新包没有标题。用缓存的原始标题补发一次标题更新，让 HUD 切换样式
                        // 新样式没有自定义贴图时，补发的标题会去掉旧标记，HUD 就会恢复原版进度条
                        Title title = this.title(player, previous.component(), marker, previous);
                        this.titles.put(bar, title);
                        original.translate(session, BossEventPacketProxy.INSTANCE.withTitle(packet.withAction(BossBarAction.UPDATE_TITLE), title.displayed()));
                    }
                }
            }
            case REMOVE -> {
                this.titles.remove(session.getEntityCache().getBossBar(packet.getUuid()));
                original.translate(session, packet);
            }
            default -> original.translate(session, packet);
        }
    }

    private String marker(ClientboundBossEventPacket packet) {
        return this.markers[packet.getColor().ordinal()][packet.getDivision().ordinal()];
    }

    private Title title(GeyserPlayer player, Object component, @Nullable String marker, @Nullable Title previous) {
        String locale = player.clientPackLoaded() ? player.locale() : null;
        String encoded;
        if (locale != null && previous != null && locale.equals(previous.cachedLocale()) && component.equals(previous.component())) {
            if (Objects.equals(marker, previous.marker())) {
                return previous;
            }
            encoded = previous.encoded();
        } else {
            encoded = locale == null ? null : this.encode(component, locale);
            if (encoded == null || GeyserTextParts.isTranslatable(component)) {
                locale = null;
            }
        }
        Object displayed = encoded != null && BossBarTitleCodec.fits(encoded, marker) ? GeyserTextParts.resolvedText(encoded) : component;
        if (marker != null) {
            AdventureComponentProxy components = AdventureComponentProxy.INSTANCE;
            displayed = components.children(components.text(marker + "§r"), List.of(displayed));
        }
        return new Title(component, encoded, marker, locale, displayed);
    }

    @Nullable
    private String encode(Object component, String locale) {
        try {
            List<GuiTitlePart> parts = GeyserTextParts.collectTitle(component, locale);
            if (parts == null) {
                return null;
            }
            ContainerTitleLayout.MeasuredLayout measured = this.layout.layoutBossBar(parts, this.fontBaselines);
            return BossBarTitleCodec.encodePositioned(measured, this.baselineCount, layer -> GeyserTextParts.serializeLayer(layer, parts, locale));
        } catch (UnsupportedOperationException ignored) {
            return null;
        } catch (RuntimeException exception) {
            if (GeyserConfig.debug()) {
                CraftEngineGeyserExtension.instance().logger().error("Failed to lay out boss bar title", exception);
            }
            return null;
        }
    }

    private record Title(Object component, @Nullable String encoded, @Nullable String marker, @Nullable String cachedLocale, Object displayed) {

        ClientboundBossEventPacket apply(ClientboundBossEventPacket packet) {
            return this.displayed == this.component ? packet : BossEventPacketProxy.INSTANCE.withTitle(packet, this.displayed);
        }
    }
}
