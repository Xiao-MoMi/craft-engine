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

import java.util.*;
import java.util.function.Consumer;

public final class BetterHudSession {
    static final int MAX_SOURCES = 7;
    private final Layout layout;
    private final BetterHudProjector projector;
    private final TitleSession titles;
    private final String locale;
    private final Consumer<BedrockPacket> write;
    private final Map<UUID, Bar> bars = new HashMap<>();
    private final List<Bar> sources = new ArrayList<>();
    private boolean projecting;
    private String displayed = "";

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
        if (frame.equals(this.layout.prefix())) {
            if (!this.projecting) {
                this.projecting = true;
                this.display(null);
            }
            return;
        }
        this.clearSources();
        this.send("");
    }

    private void clearSources() {
        this.projecting = false;
        for (Bar bar : this.sources) {
            bar.clearSource();
        }
        this.sources.clear();
    }

    public void suspend() {
        this.clearSources();
        this.displayed = "";
        // 资源包暂时不可用时，上游不会重发 ADD。只保留恢复同一 UUID 所需的样式和可见性。
        for (Bar bar : this.bars.values()) {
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
        BossBarAction action = packet.getAction();
        if (action == BossBarAction.ADD) {
            Bar bar = this.bars.computeIfAbsent(id, key -> new Bar());
            bar.health = packet.getHealth();
            bar.style(packet);
            bar.flags(packet);
            return this.filterTitle(bar, packet);
        }
        Bar bar = this.bars.get(id);
        if (bar == null) {
            if (action == BossBarAction.UPDATE_TITLE) {
                Object original = BossEventPacketProxy.INSTANCE.title(packet);
                if (this.isHudTitle(original)) {
                    Object merged = this.mergedTitle(original);
                    return merged == null ? null : BossEventPacketProxy.INSTANCE.withTitle(packet, merged);
                }
            }
            return packet;
        }
        switch (action) {
            case UPDATE_TITLE -> {
                return this.filterTitle(bar, packet);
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

    @Nullable
    private ClientboundBossEventPacket filterTitle(Bar bar, ClientboundBossEventPacket packet) {
        boolean update = packet.getAction() == BossBarAction.UPDATE_TITLE;
        Object original = BossEventPacketProxy.INSTANCE.title(packet);
        boolean unchanged = bar.source != null && original.equals(bar.source);
        if (update && unchanged) {
            return null;
        }
        boolean visible = bar.visible;
        Object previous = bar.merged;
        Object title = unchanged ? previous : this.title(bar, original, update);
        bar.visible = title != null;
        bar.merged = bar.hud ? title : null;
        if (title == null) {
            return visible ? new ClientboundBossEventPacket(packet.getUuid()) : null;
        }
        if (update) {
            // 同一 UUID 从 HUD 切回普通条时，客户端需要带最新进度和样式的完整 ADD。
            if (!visible) {
                return bar.restore(packet, title);
            }
            if (bar.hud && title.equals(previous)) {
                return null;
            }
        }
        return title == original ? packet : BossEventPacketProxy.INSTANCE.withTitle(packet, title);
    }

    private void hide(Bar bar) {
        if (bar.source == null) {
            return;
        }
        int index = this.sources.indexOf(bar);
        this.sources.remove(index);
        bar.clearSource();
        if (index < MAX_SOURCES) {
            this.display(null);
        }
    }

    private boolean waiting(Bar bar) {
        if (this.sources.size() <= MAX_SOURCES) {
            return false;
        }
        for (int i = 0; i < MAX_SOURCES; i++) {
            if (this.sources.get(i) == bar) {
                return false;
            }
        }
        return true;
    }

    private boolean display(@Nullable Bar changed) {
        if (!this.projecting || (changed != null && this.waiting(changed))) {
            return true;
        }
        if (this.sources.isEmpty()) {
            this.send("");
            return false;
        }
        // 按首次加入 HUD 的顺序绘制。更新不改变层叠顺序，移除时从等待的来源中补位。
        this.projector.begin();
        boolean merged = false;
        for (int i = 0, size = Math.min(MAX_SOURCES, this.sources.size()); i < size; i++) {
            Bar bar = this.sources.get(i);
            boolean hasTitle = this.projector.collect(bar.source, this.locale, bar.cacheFor(size));
            if (bar == changed) {
                merged = hasTitle;
            }
        }
        this.send(this.projector.finish(this.displayed));
        return merged;
    }

    private void send(String frame) {
        if (!this.displayed.equals(frame)) {
            this.displayed = frame;
            this.titles.updateHud(frame, this.write);
        }
    }

    @Nullable
    private Object title(Bar bar, Object title, boolean update) {
        if (!this.isHudTitle(title)) {
            this.hide(bar);
            if (update && bar.hud && AdventureComponentProxy.INSTANCE.text("").equals(title)) {
                return null;
            }
            bar.hud = false;
            return title;
        }
        bar.hud = true;
        // BossBar 可能先于布局握手到达。只保留各条仍有效的最新组件，握手通过后再投影。
        if (this.projector != null) {
            if (bar.source == null) {
                this.sources.add(bar);
            } else if (bar.cache != null) {
                bar.cache.clear();
            }
            bar.source = title;
            if (!this.display(bar)) {
                return null;
            }
        }
        // BetterHud 合并首个普通 BossBar 时，把原始标题的每个子组件都设为 default 字体。
        return this.mergedTitle(title);
    }

    @Nullable
    private Object mergedTitle(Object component) {
        if (this.layout.defaultFont() == null) {
            return null;
        }
        AdventureComponentProxy proxy = AdventureComponentProxy.INSTANCE;
        if (this.layout.defaultFont().equals(proxy.font(component))) {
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
        if (this.layout.spaceFont().equals(proxy.font(component)) && AdventureTextComponentProxy.CLASS.isInstance(component)) {
            String text = AdventureTextComponentProxy.INSTANCE.content(component);
            if (!text.isEmpty() && text.codePointAt(0) == 0xCFFFF) {
                return true;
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
        private BetterHudProjector.Cache cache;
        private Object merged;
        private boolean visible;
        private boolean hud;

        private void style(ClientboundBossEventPacket packet) {
            this.color = packet.getColor();
            this.division = packet.getDivision();
        }

        private void flags(ClientboundBossEventPacket packet) {
            this.darkenSky = packet.isDarkenSky();
            this.playEndMusic = packet.isPlayEndMusic();
            this.showFog = packet.isShowFog();
        }

        private void clearSource() {
            this.source = null;
            this.cache = null;
        }

        @Nullable
        private BetterHudProjector.Cache cacheFor(int activeSources) {
            // 单条标题的重复更新已在入口过滤，只有多条合成才会重绘未变化的来源。
            if (activeSources == 1) {
                this.cache = null;
            } else if (this.cache == null) {
                this.cache = new BetterHudProjector.Cache();
            }
            return this.cache;
        }

        private ClientboundBossEventPacket restore(ClientboundBossEventPacket packet, Object title) {
            ClientboundBossEventPacket add = packet.withAction(BossBarAction.ADD).withHealth(this.health)
                    .withColor(this.color).withDivision(this.division)
                    .withDarkenSky(this.darkenSky).withPlayEndMusic(this.playEndMusic).withShowFog(this.showFog);
            return BossEventPacketProxy.INSTANCE.withTitle(add, title);
        }
    }

    public record Layout(String prefix, @Nullable Object defaultFont, Object spaceFont, @Nullable BetterHudMapping mapping) {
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
                if (!data.has("space_font") && !defaultFont.equals(namespace + ":default")) {
                    throw new IllegalArgumentException("Missing space_font for obfuscated BetterHud layout");
                }
                String spaceFont = data.has("space_font") ? data.get("space_font").getAsString() : namespace + ":space";
                return new Layout(prefix, keys.key(defaultFont), keys.key(spaceFont), null);
            }
            BetterHudMapping mapping = BetterHudMapping.decode(Base64.getDecoder().decode(data.get("mapping").getAsString()));
            Object defaultFont = mapping.defaultFont().isEmpty() ? null : keys.key(mapping.defaultFont());
            return new Layout(prefix, defaultFont, keys.key(mapping.spaceFont()), mapping);
        }
    }
}
