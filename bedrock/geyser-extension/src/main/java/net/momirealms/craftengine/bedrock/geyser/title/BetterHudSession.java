package net.momirealms.craftengine.bedrock.geyser.title;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.geyser.proxy.network.BossEventPacketProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureComponentProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureKeyProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureTextComponentProxy;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarAction;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarColor;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarDivision;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundBossEventPacket;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

public final class BetterHudSession {
    private final Layout layout;
    private final BetterHudProjector projector;
    private final TitleSession titles;
    private final String locale;
    private boolean projecting;
    private Bar active;
    private long revision;
    private String displayed = "";
    private final Consumer<BedrockPacket> write;
    private final Map<UUID, Bar> bars = new HashMap<>();

    public BetterHudSession(Layout layout, TitleSession titles, Consumer<BedrockPacket> write, String locale) {
        this.locale = locale;
        this.layout = layout;
        BetterHudMapping mapping = layout.mapping();
        this.projector = mapping == null ? null : new BetterHudProjector(layout.prefix(), mapping, layout.defaultFont());
        this.titles = titles;
        this.write = write;
    }

    public void update(String frame) {
        if (this.projector == null) {
            boolean matched = frame.length() > BetterHudFrame.PREFIX_BYTES && frame.startsWith(this.layout.prefix());
            this.titles.updateHud(matched ? frame : "", this.write);
            return;
        }
        this.projecting = frame.equals(this.layout.prefix());
        if (!this.projecting) {
            this.hide(this.active);
            for (Bar bar : this.bars.values()) {
                bar.source = null;
            }
        }
    }

    public void suspend() {
        this.projecting = false;
        this.active = null;
        this.displayed = "";
        // 资源包暂时不可用时，上游不会重发 ADD。只保留恢复同一 UUID 所需的样式和可见性。
        for (Bar bar : this.bars.values()) {
            bar.source = null;
            bar.merged = null;
        }
        this.titles.resetDisplay(this.write);
    }

    public void reset() {
        this.bars.clear();
        this.suspend();
    }

    @Nullable
    public ClientboundBossEventPacket filter(ClientboundBossEventPacket packet) {
        UUID id = packet.getUuid();
        if (packet.getAction() == BossBarAction.ADD) {
            Bar bar = new Bar(packet);
            this.hide(this.bars.put(id, bar));
            Object original = BossEventPacketProxy.INSTANCE.title(packet);
            Object title = this.title(bar, original);
            bar.updateTitle(title);
            if (title == null) {
                return null;
            }
            return title == original ? packet : BossEventPacketProxy.INSTANCE.withTitle(packet, title);
        }
        Bar bar = this.bars.get(id);
        if (bar == null) {
            if (packet.getAction() == BossBarAction.UPDATE_TITLE) {
                Object original = BossEventPacketProxy.INSTANCE.title(packet);
                if (this.isHudTitle(original)) {
                    Object merged = this.mergedTitle(original);
                    return merged == null ? null : BossEventPacketProxy.INSTANCE.withTitle(packet, merged);
                }
            }
            return packet;
        }
        switch (packet.getAction()) {
            case UPDATE_TITLE -> {
                Object original = BossEventPacketProxy.INSTANCE.title(packet);
                Object title = this.title(bar, original);
                boolean visible = bar.visible;
                Object previous = bar.merged;
                bar.updateTitle(title);
                if (title == null) {
                    return visible ? new ClientboundBossEventPacket(id) : null;
                }
                if (!visible) {
                    // 同一 UUID 可在普通标题与 HUD 之间切换。恢复时必须用最新进度和样式重建完整的 ADD。
                    return bar.restore(packet, title);
                }
                if (bar.hud && title.equals(previous)) {
                    return null;
                }
                return title == original ? packet : BossEventPacketProxy.INSTANCE.withTitle(packet, title);
            }
            case UPDATE_HEALTH -> {
                bar.health = packet.getHealth();
            }
            case UPDATE_STYLE -> {
                bar.style(packet);
            }
            case UPDATE_FLAGS -> {
                bar.flags(packet);
            }
            case REMOVE -> {
                this.bars.remove(id);
                this.hide(bar);
            }
        }
        return bar.visible ? packet : null;
    }

    private void hide(@Nullable Bar bar) {
        if (bar != null && bar == this.active) {
            bar.source = null;
            this.active = null;
            if (this.projecting) {
                for (Bar candidate : this.bars.values()) {
                    if (candidate.source != null && (this.active == null || candidate.revision > this.active.revision)) {
                        this.active = candidate;
                    }
                }
                if (this.active != null) {
                    this.display(this.active.source);
                    return;
                }
            }
            this.displayed = "";
            this.titles.updateHud("", this.write);
        }
    }

    private void display(Object title) {
        String frame = this.projector.project(title, this.locale, this.displayed);
        if (!this.displayed.equals(frame)) {
            this.displayed = frame;
            this.titles.updateHud(frame, this.write);
        }
    }

    @Nullable
    private Object title(Bar bar, Object title) {
        if (bar.source != null && title.equals(bar.source)) {
            return bar.merged;
        }
        if (!this.isHudTitle(title)) {
            this.hide(bar);
            bar.source = null;
            if (bar.hud && AdventureComponentProxy.INSTANCE.text("").equals(title)) {
                return null;
            }
            bar.hud = false;
            return title;
        }
        bar.hud = true;
        // CLEAR 只停止投影，BetterHud 仍会发送 Java 字形，合并的普通标题仍需还原。
        if (this.projecting) {
            this.active = bar;
            bar.revision = ++this.revision;
            bar.source = title;
            this.display(title);
            if (!this.projector.merged()) {
                return null;
            }
        }
        // BetterHud 合并首个普通 BossBar 时，把原始标题的每个子组件都设为 default 字体。
        return this.mergedTitle(title);
    }

    @Nullable
    private Object mergedTitle(Object component) {
        AdventureComponentProxy proxy = AdventureComponentProxy.INSTANCE;
        if (this.layout.defaultFont() != null && this.layout.defaultFont().equals(proxy.font(component))) {
            return this.restoreFont(component);
        }
        Object first = null;
        List<Object> parts = null;
        List<Object> children = proxy.children(component);
        for (int i = 0; i < children.size(); i++) {
            Object part = this.mergedTitle(children.get(i));
            if (part == null) {
                continue;
            }
            if (first == null) {
                first = part;
            } else {
                if (parts == null) {
                    parts = new ArrayList<>();
                    parts.add(first);
                }
                parts.add(part);
            }
        }
        return parts == null ? first : proxy.children(proxy.text(""), parts);
    }

    private Object restoreFont(Object component) {
        AdventureComponentProxy proxy = AdventureComponentProxy.INSTANCE;
        List<Object> children = proxy.children(component);
        Object restored = proxy.font(component, null);
        if (children.isEmpty()) {
            return restored;
        }
        List<Object> parts = new ArrayList<>(children.size());
        for (int i = 0; i < children.size(); i++) {
            parts.add(this.restoreFont(children.get(i)));
        }
        return proxy.children(restored, parts);
    }

    private boolean isHudTitle(Object component) {
        AdventureComponentProxy proxy = AdventureComponentProxy.INSTANCE;
        Object font = proxy.font(component);
        if (font != null && AdventureTextComponentProxy.CLASS.isInstance(component)) {
            String text = AdventureTextComponentProxy.INSTANCE.content(component);
            if (!text.isEmpty() && text.codePointAt(0) == 0xCFFFF) {
                boolean matches = this.layout.spaceFont() == null
                        ? AdventureKeyProxy.INSTANCE.asString(font).startsWith(this.layout.fontPrefix())
                        : font.equals(this.layout.spaceFont());
                if (matches) {
                    return true;
                }
            }
        }
        List<Object> children = proxy.children(component);
        for (int i = 0, size = children.size(); i < size; i++) {
            if (this.isHudTitle(children.get(i))) {
                return true;
            }
        }
        return false;
    }

    private static final class Bar {
        private BossBarColor color;
        private BossBarDivision division;
        private boolean darkenSky;
        private boolean playEndMusic;
        private boolean showFog;
        private float health;
        private Object source;
        private long revision;
        private Object merged;
        private boolean visible;
        private boolean hud;

        private Bar(ClientboundBossEventPacket add) {
            this.health = add.getHealth();
            this.style(add);
            this.flags(add);
        }

        private void style(ClientboundBossEventPacket packet) {
            this.color = packet.getColor();
            this.division = packet.getDivision();
        }

        private void flags(ClientboundBossEventPacket packet) {
            this.darkenSky = packet.isDarkenSky();
            this.playEndMusic = packet.isPlayEndMusic();
            this.showFog = packet.isShowFog();
        }

        private void updateTitle(@Nullable Object title) {
            this.visible = title != null;
            this.merged = this.hud ? title : null;
        }

        private ClientboundBossEventPacket restore(ClientboundBossEventPacket packet, Object title) {
            ClientboundBossEventPacket add = packet.withAction(BossBarAction.ADD).withHealth(this.health)
                    .withColor(this.color).withDivision(this.division)
                    .withDarkenSky(this.darkenSky).withPlayEndMusic(this.playEndMusic).withShowFog(this.showFog);
            return BossEventPacketProxy.INSTANCE.withTitle(add, title);
        }
    }

    public record Layout(String fontPrefix, String prefix, @Nullable Object defaultFont, @Nullable Object spaceFont, @Nullable BetterHudMapping mapping) {
        @Nullable
        public static Layout read(JsonObject styles) {
            JsonObject data = styles.getAsJsonObject("better_hud");
            if (data == null || !data.has("namespace") || !data.has("prefix")) {
                return null;
            }
            String namespace = data.get("namespace").getAsString();
            String prefix = data.get("prefix").getAsString();
            if (namespace.isEmpty() || !BetterHudFrame.validPrefix(prefix)) {
                throw new IllegalArgumentException("Invalid BetterHud layout");
            }
            AdventureKeyProxy keys = AdventureKeyProxy.INSTANCE;
            if (!data.has("mapping")) {
                String defaultFont = data.has("default_font") ? data.get("default_font").getAsString() : namespace + ":default";
                return new Layout(namespace + ':', prefix, keys.key(defaultFont), null, null);
            }
            BetterHudMapping mapping = BetterHudMapping.decode(Base64.getDecoder().decode(data.get("mapping").getAsString()));
            Object defaultFont = mapping.defaultFont().isEmpty() ? null : keys.key(mapping.defaultFont());
            return new Layout(namespace + ':', prefix, defaultFont, keys.key(mapping.spaceFont()), mapping);
        }
    }
}
