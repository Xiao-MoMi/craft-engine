package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import kr.toxicity.hud.animation.AnimationLocation;
import kr.toxicity.hud.animation.AnimationType;
import kr.toxicity.hud.api.BetterHud;
import kr.toxicity.hud.api.BetterHudAPI;
import kr.toxicity.hud.api.compass.Compass;
import kr.toxicity.hud.api.configuration.HudComponentSupplier;
import kr.toxicity.hud.api.configuration.HudObject;
import kr.toxicity.hud.api.hud.Hud;
import kr.toxicity.hud.api.listener.HudListener;
import kr.toxicity.hud.api.player.HudPlayer;
import kr.toxicity.hud.api.update.UpdateEvent;
import kr.toxicity.hud.api.update.UpdateReason;
import kr.toxicity.hud.api.yaml.YamlElement;
import kr.toxicity.hud.api.yaml.YamlObject;
import kr.toxicity.hud.background.HudBackground;
import kr.toxicity.hud.element.ImageElement;
import kr.toxicity.hud.equation.TEquation;
import kr.toxicity.hud.image.LoadedImage;
import kr.toxicity.hud.image.NamedLoadedImage;
import kr.toxicity.hud.image.enums.ImageType;
import kr.toxicity.hud.layout.*;
import kr.toxicity.hud.location.GuiLocation;
import kr.toxicity.hud.location.PixelLocation;
import kr.toxicity.hud.manager.LayoutManager;
import kr.toxicity.hud.manager.PlaceholderManagerImpl;
import kr.toxicity.hud.manager.PlayerManagerImpl;
import kr.toxicity.hud.placeholder.ConditionBuilder;
import kr.toxicity.hud.placeholder.Placeholder;
import kr.toxicity.hud.placeholder.PlaceholderSource;
import kr.toxicity.hud.shaded.kotlin.Pair;
import kr.toxicity.hud.shader.RenderScale;
import kr.toxicity.hud.text.HudTextArray;
import kr.toxicity.hud.text.ImageTextScale;
import kr.toxicity.hud.text.TextScale;
import kr.toxicity.hud.util.ImagesKt;
import kr.toxicity.hud.util.SerializersKt;
import kr.toxicity.hud.util.YamlsKt;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.*;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudText.Background;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudText.Icon;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudText.Legacy;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudText.Options;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack.ImageProperties;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudTextures;
import net.momirealms.craftengine.core.plugin.compatibility.BetterHudProvider;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.core.util.ImageUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BetterHudAdapter {
    private final BetterHud api;
    private final int refreshTicks;
    private final BetterHudPointers pointers;
    private final int staticGuiScale;
    private Map<HudObject.Identifier, Definition> definitions = Map.of();

    BetterHudAdapter(int refreshTicks, BetterHudPointers pointers, int staticGuiScale) {
        this.api = BetterHudAPI.inst();
        this.refreshTicks = refreshTicks;
        this.pointers = pointers;
        this.staticGuiScale = staticGuiScale;
    }

    @Nullable
    BetterHudPack load(BetterHudConfig settings, PluginLogger logger, BooleanSupplier cancelled) {
        Loader loader = new Loader(settings, logger, cancelled);
        Map<HudObject.Identifier, Definition> result = new HashMap<>();
        loader.config.huds.entries.forEach((name, section) -> {
            if (cancelled.getAsBoolean()) {
                return;
            }
            Hud hud = this.api.getHudManager().getHud(name);
            boolean allowHeads = loader.config.huds.allowHeads(name, logger);
            if (hud instanceof PlaceholderSource source && section.get("layouts") instanceof YamlObject layouts) {
                try {
                    Predicate<HudPlayer> visible = YamlsKt.toConditions(section, source).build(UpdateEvent.EMPTY)::invoke;
                    List<BetterHudLayout> compiled = new ArrayList<>();
                    for (Map.Entry<String, YamlElement> entry : layouts) {
                        if (entry.getValue() instanceof YamlObject placement) {
                            LayoutGroup group = LayoutManager.INSTANCE.getLayout(placement.getAsString("name", ""));
                            if (group != null) {
                                loader.compile(compiled, hud, group, placement, allowHeads);
                            }
                        }
                    }
                    BetterHudLayout.Hud layout = new BetterHudLayout.Hud(hud.identifier(), visible, List.copyOf(compiled));
                    result.put(layout.identifier(), new Definition(layout, null, new Diagnostic("HUD " + name)));
                } catch (RuntimeException | LinkageError failure) {
                    loader.warn("Skipping BetterHud HUD " + name + " on Bedrock. " + failure);
                }
            }
        });
        loader.config.compasses.forEach((name, config) -> {
            if (cancelled.getAsBoolean()) {
                return;
            }
            Compass compass = this.api.getCompassManager().getCompass(name);
            if (compass instanceof PlaceholderSource source) {
                int slots = loader.slots.size();
                int textures = loader.textures.images().size();
                try {
                    BetterHudCompass compiled = BetterHudCompass.compile(compass, source, config.section(), config.assets(), loader);
                    if (compiled != null) {
                        result.put(compiled.identifier(), new Definition(null, compiled, new Diagnostic("compass " + name)));
                        return;
                    }
                } catch (RuntimeException | LinkageError failure) {
                    loader.warn("Skipping BetterHud compass " + name + " on Bedrock. " + failure);
                }
                loader.rollback(slots, textures);
            }
        });
        loader.appendHeads();
        if (cancelled.getAsBoolean()) {
            return null;
        }
        String namespace = this.api.getEncodedNamespace();
        BetterHudPack pack = new BetterHudPack(namespace, BetterHudConfig.fonts(namespace), loader.slots, loader.textures.images());
        this.definitions = Map.copyOf(result);
        return pack;
    }

    BetterHudProvider.Renderer newRenderer(PluginLogger logger) {
        Session session = new Session(this.definitions, logger, this.pointers);
        return (playerId, frame) -> session.render(this.api.isOnReload() ? null : this.api.getPlayerManager().getHudPlayer(playerId), frame);
    }

    record Definition(@Nullable BetterHudLayout.Hud hud, @Nullable BetterHudCompass compass, Diagnostic diagnostic) {
    }

    static final class Session {
        private final Map<HudObject.Identifier, Definition> definitions;
        private final PluginLogger logger;
        private final Map<HudObject.Identifier, Entry> entries = new HashMap<>();
        private final BetterHudPointers pointers;
        private BetterHudPointers.Snapshot snapshot;
        private UUID id;

        Session(Map<HudObject.Identifier, Definition> definitions, PluginLogger logger, BetterHudPointers pointers) {
            this.pointers = pointers;
            this.definitions = definitions;
            this.logger = logger;
        }

        void render(@Nullable HudPlayer player, BetterHudFrame frame) {
            if (player == null || !player.isHudEnabled()) {
                this.entries.clear();
                this.snapshot = null;
                return;
            }
            if (!player.uuid().equals(this.id)) {
                this.id = player.uuid();
                this.entries.clear();
                this.snapshot = null;
            }
            Map<HudObject.Identifier, HudComponentSupplier<?>> active = player.getHudObjects();
            long tick = player.getTick();
            int seen = 0;
            for (HudObject.Identifier identifier : active.keySet()) {
                Entry entry = this.entries.get(identifier);
                if (entry == null) {
                    Definition definition = this.definitions.get(identifier);
                    if (definition == null) {
                        continue;
                    }
                    if (definition.compass != null && this.snapshot == null) {
                        this.snapshot = this.pointers.newSnapshot();
                    }
                    entry = new Entry(definition, this.snapshot);
                    this.entries.put(identifier, entry);
                }
                seen++;
                Definition definition = entry.definition;
                try {
                    if (definition.hud != null) {
                        definition.hud.render(player, tick, frame, entry.caches, this.logger);
                    } else {
                        definition.compass.render(player, tick, frame, entry.compass, this.logger);
                    }
                } catch (RuntimeException | LinkageError failure) {
                    this.entries.remove(identifier);
                    seen--;
                    definition.diagnostic.report(this.logger, failure);
                }
            }
            if (this.entries.size() != seen) {
                this.entries.keySet().removeIf(key -> !active.containsKey(key));
            }
        }

        private static final class Entry {
            private final Definition definition;
            private final Cache[] caches;
            private final BetterHudCompass.Cache compass;

            private Entry(Definition definition, @Nullable BetterHudPointers.Snapshot snapshot) {
                this.definition = definition;
                this.caches = definition.hud == null ? null : new Cache[definition.hud.layouts().size()];
                this.compass = definition.compass == null ? null : new BetterHudCompass.Cache(definition.compass, snapshot);
            }
        }
    }

    static final class ListenerEvent implements UpdateEvent {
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

    private record ColorRule(Predicate<HudPlayer> condition, int color) {
    }

    private record PendingHead(List<Layer> layers, GuiLocation gui, HeadLayout head, double opacity, String description) {
    }

    private final class Loader implements BetterHudCompass.Assets {
        private static final Pattern INLINE = Pattern.compile("<(?:image|img|shift|space):", Pattern.CASE_INSENSITIVE);
        private final Animation loop = Animation.loop(BetterHudAdapter.this.refreshTicks, BetterHudConfig.tickSpeed());
        private final BetterHudConfig config;
        private final List<BetterHudPack.Slot> slots = new ArrayList<>();
        private final List<PendingHead> pendingHeads = new ArrayList<>();
        private final BetterHudTextures textures = new BetterHudTextures();
        private final BooleanSupplier cancelled;
        private final Set<Integer> layerTextures = new LinkedHashSet<>();
        private final PluginLogger logger;

        private Loader(BetterHudConfig config, PluginLogger logger, BooleanSupplier cancelled) {
            this.logger = logger;
            this.cancelled = cancelled;
            this.config = config;
        }

        private void compile(List<BetterHudLayout> result, Hud hud, LayoutGroup group, YamlObject placement, boolean allowHeads) {
            int slots = this.slots.size();
            int textures = this.textures.images().size();
            int heads = this.pendingHeads.size();
            String name = hud.getName() + "/" + group.getId();
            try {
                result.add(this.layout(group, placement, name, hud.tick(), allowHeads));
            } catch (RuntimeException | LinkageError failure) {
                this.rollback(slots, textures);
                this.pendingHeads.subList(heads, this.pendingHeads.size()).clear();
                this.warn("Skipping BetterHud layout " + name + " on Bedrock. " + failure);
            }
        }

        private BetterHudLayout layout(LayoutGroup group, YamlObject placement, String name, long interval, boolean allowHeads) {
            GuiLocation gui = new GuiLocation(placement);
            if (placement.get("gui") instanceof YamlObject extra) {
                gui = gui.plus(new GuiLocation(extra));
            }
            PixelLocation pixel = placement.get("pixel") instanceof YamlObject location
                    ? new PixelLocation(location) : PixelLocation.Companion.getZero();
            YamlObject section = this.config.layouts.get(group.getId());
            List<Layer> layers = new ArrayList<>();
            this.layerTextures.clear();
            AnimationLocation animation = group.getAnimation();
            Set<Double> levels = new LinkedHashSet<>();
            double peak = 0;
            for (PixelLocation offset : animation.getLocation()) {
                double alpha = Math.clamp(offset.getOpacity(), 0, 1);
                if (alpha > 0) {
                    levels.add(alpha);
                    peak = Math.max(peak, alpha);
                }
            }
            if (levels.size() > 1 && (!group.getText().isEmpty() || (allowHeads && !group.getHead().isEmpty()))) {
                this.warn("BetterHud " + name + " uses animated opacity. Direct labels and player heads use peak opacity on visible frames");
            }
            int width = 0;
            for (String path : List.of("images", "texts", "heads")) {
                List<? extends HudLayout<?>> elements = switch (path) {
                    case "images" -> group.getImage();
                    case "texts" -> group.getText();
                    default -> allowHeads ? group.getHead() : List.of();
                };
                Iterator<Map.Entry<String, YamlElement>> options = section != null && section.get(path) instanceof YamlObject raw
                        ? raw.iterator() : Collections.emptyIterator();
                for (int i = 0; i < elements.size(); i++) {
                    HudLayout<?> element = elements.get(i);
                    YamlObject config = nextLayerConfig(options);
                    int slots = this.slots.size();
                    int textures = this.textures.images().size();
                    String description = name + "/" + path + "[" + i + "] " + element.getSource().getId();
                    try {
                        double opacity = element.getLocation().getOpacity() * pixel.getOpacity() * peak;
                        if (element instanceof HeadLayout head) {
                            if (head.getFollow() != null) {
                                this.warn("Skipping BetterHud player head " + description + " on Bedrock. Direct mode does not support follow for player heads");
                            } else {
                                this.pendingHeads.add(new PendingHead(layers, gui, head, opacity, description));
                            }
                            continue;
                        }
                        Position position = this.position(element, description);
                        if (element instanceof ImageLayout image) {
                            Image layer = this.image(
                                    gui,
                                    position,
                                    image,
                                    config,
                                    section,
                                    opacity
                            );
                            layers.add(layer);
                            width = Math.max(width, this.width(layer.pictures()));
                        } else if (element instanceof TextLayout text) {
                            layers.add(this.text(
                                    gui,
                                    position,
                                    text,
                                    config,
                                    section,
                                    opacity
                            ));
                        }
                    } catch (RuntimeException | LinkageError failure) {
                        this.rollback(slots, textures);
                        this.warn("Skipping BetterHud layer " + description + " on Bedrock. " + failure);
                    }
                }
            }
            int pivot = Align.valueOf(group.getOffset().name()).shift(width);
            Map<Double, Int2IntMap> variants = new HashMap<>();
            if (levels.size() > 1 && !this.textures.fitsVariants(this.layerTextures, levels.size() - 1)) {
                this.warn("BetterHud " + name + " opacity animation exceeds the texture budget. Using peak opacity on visible frames");
            } else if (levels.size() > 1 && !this.layerTextures.isEmpty()) {
                for (double alpha : levels) {
                    if (this.cancelled.getAsBoolean()) {
                        break;
                    }
                    if (alpha < peak) {
                        Int2IntMap remap = new Int2IntOpenHashMap();
                        for (int id : this.layerTextures) {
                            BufferedImage faded = ImagesKt.withOpacity(this.textures.images().get(id), alpha / peak);
                            remap.put(id, this.texture(faded));
                        }
                        variants.put(alpha, remap);
                    }
                }
            }
            for (Layer layer : layers) {
                if (layer instanceof Image image) {
                    this.configureImageSlots(image, !variants.isEmpty());
                }
            }
            List<Offset> offsets = new ArrayList<>(animation.getLocation().size());
            for (PixelLocation offset : animation.getLocation()) {
                offsets.add(new Offset(offset.getX(), offset.getY(), offset.getOpacity() > 0 && pixel.getOpacity() > 0, pivot, variants.get(offset.getOpacity())));
            }
            return new BetterHudLayout(
                    pixel.getX(),
                    pixel.getY(),
                    width,
                    Align.valueOf(group.getAlign().name()),
                    List.copyOf(offsets),
                    animation.getType() == AnimationType.PLAY_ONCE ? Animation.PLAY_ONCE : this.loop,
                    Collections.unmodifiableList(layers),
                    group.getConditions().build(UpdateEvent.EMPTY)::invoke,
                    interval,
                    new Diagnostic(name)
            );
        }

        @Nullable
        private static YamlObject nextLayerConfig(Iterator<Map.Entry<String, YamlElement>> options) {
            while (options.hasNext()) {
                if (options.next().getValue() instanceof YamlObject layer) {
                    return layer;
                }
            }
            return null;
        }

        private Position position(HudLayout<?> layer, String name) {
            PixelLocation location = layer.getLocation();
            Predicate<HudPlayer> visible = location.getOpacity() > 0 ? layer.getConditions().build(UpdateEvent.EMPTY)::invoke : player -> false;
            Follow follow = null;
            if (layer.getFollow() != null) {
                Placeholder<?> placeholder = PlaceholderManagerImpl.INSTANCE.find(layer.getFollow(), layer).build(UpdateEvent.EMPTY);
                follow = new Follow(viewer -> PlayerManagerImpl.INSTANCE.getHudPlayer(placeholder.value(viewer).toString()), layer.getCancelIfFollowerNotExists());
            }
            Scale scale = this.scale(layer.getRenderScale().getScale(), name);
            if (layer instanceof TextLayout && scale.horizontal() != scale.vertical()) {
                this.warn("BetterHud " + name + " uses non-uniform text scaling. Bedrock uses X for positioning and Y for font size");
            }
            return new Position(
                    this.slots.size(),
                    location.getX(),
                    location.getY(),
                    visible,
                    layer.getTick(),
                    follow,
                    new Diagnostic(name),
                    scale
            );
        }

        @Override
        public Scale scale(RenderScale.Scale render, String name) {
            int divisor = render.getStaticScale() ? BetterHudAdapter.this.staticGuiScale : 1;
            double x = render.getX() / divisor;
            double y = render.getY() / divisor;
            if (!Double.isFinite(x) || !Double.isFinite(y) || x <= 0 || y <= 0) {
                throw new IllegalArgumentException("Unsupported render-scale " + x + " x " + y);
            }
            if (render.getStaticScale() && divisor == 1) {
                this.warn("BetterHud " + name + " uses static-scale. Set static-gui-scale to the reference Java GUI scale for Bedrock");
            }
            return new Scale(x, y);
        }

        private void appendHeads() {
            // 动态堆叠图片和罗盘会按可用槽位缩减数量，头像只使用它们编译后剩余的槽位。
            for (int i = 0; i < this.pendingHeads.size(); i++) {
                if (this.cancelled.getAsBoolean()) {
                    return;
                }
                if (this.remainingSlots() == 0) {
                    this.warn("Skipping " + (this.pendingHeads.size() - i) + " BetterHud player heads on Bedrock. No remaining slots");
                    return;
                }
                PendingHead pending = this.pendingHeads.get(i);
                try {
                    HeadLayout head = pending.head;
                    Position position = this.position(head, pending.description);
                    Head layer = new Head(position, Math.multiplyExact(head.getSource().getPixel(), 8), Align.valueOf(head.getAlign().name()));
                    this.reserve(1, new BetterHudPack.Slot(
                            pending.gui.getX(),
                            pending.gui.getY(),
                            head.getLayer(),
                            BetterHudMapping.Kind.HEAD,
                            1,
                            pending.opacity,
                            ImageProperties.include(null, position.scale().x(layer.size()), position.scale().y(layer.size()), -1)
                    ));
                    pending.layers.add(layer);
                } catch (RuntimeException | LinkageError failure) {
                    this.warn("Skipping BetterHud layer " + pending.description + " on Bedrock. " + failure);
                }
            }
        }

        private void configureImageSlots(Image image, boolean animatedOpacity) {
            if (!image.pictures().children().isEmpty()) {
                return;
            }
            // 染色和透明度只会替换纹理。堆叠与单图都按最终绘制尺寸判断，不能使用排版宽度。
            boolean dynamicTexture = animatedOpacity || !image.tints().isEmpty();
            Scale scale = image.position().scale();
            ImageProperties properties = null;
            for (Picture picture : image.pictures().frames()) {
                int texture = dynamicTexture ? -1 : picture.texture();
                properties = ImageProperties.include(properties, picture.drawWidth(scale), scale.y(picture.height()), texture);
            }
            if (properties == null || (properties.width() == 0 && properties.height() == 0 && properties.texture() < 0)) {
                return;
            }
            int first = image.position().slot();
            int count = image.stacking() == null ? 1 : image.stacking().capacity();
            BetterHudPack.Slot slot = this.slots.get(first);
            BetterHudPack.Slot fixed = new BetterHudPack.Slot(
                    slot.guiX(),
                    slot.guiY(),
                    slot.layer(),
                    slot.kind(),
                    slot.scale(),
                    slot.opacity(),
                    properties
            );
            for (int i = 0; i < count; i++) {
                this.slots.set(first + i, fixed);
            }
        }

        private Image image(
                GuiLocation gui,
                Position position,
                ImageLayout image,
                @Nullable YamlObject config,
                @Nullable YamlObject section,
                double opacity
        ) {
            ImageElement source = image.getSource();
            Stacking stacking = this.stacking(image, config);
            int count = stacking == null ? 1 : stacking.capacity();
            this.reserve(count, new BetterHudPack.Slot(gui.getX(), gui.getY(), image.getLayer(), BetterHudMapping.Kind.IMAGE, 1));
            HudListener listener = source.getListener() == null ? null : source.getListener().invoke(new ListenerEvent());
            int color = this.color(config);
            Pictures pictures = this.pictures(source, image.getScale(), color, opacity, new IdentityHashMap<>());
            YamlObject raw = this.config.images.get(source.getId());
            YamlObject settings = raw != null && raw.get("setting") instanceof YamlObject setting ? setting : null;
            List<Tint> tints = new ArrayList<>();
            for (ColorRule rule : this.rules(settings, config, section)) {
                int tint = ImageUtils.multiplyColor(color, rule.color);
                tints.add(new Tint(rule.condition, this.pictures(source, image.getScale(), tint, opacity, new IdentityHashMap<>())));
            }
            return new Image(
                    position,
                    pictures,
                    listener,
                    image.getClearListener() && opacity > 0,
                    source.getType() == ImageType.SINGLE,
                    stacking,
                    List.copyOf(tints)
            );
        }

        @Nullable
        private Stacking stacking(ImageLayout image, @Nullable YamlObject config) {
            if (image.getStack() == null && image.getMaxStack() == null) {
                return null;
            }
            Placeholder<?> amount = image.getStack() == null ? null : image.getStack().build(UpdateEvent.EMPTY);
            Placeholder<?> maximum = image.getMaxStack() == null ? null : image.getMaxStack().build(UpdateEvent.EMPTY);
            ToDoubleFunction<HudPlayer> stack = amount == null ? player -> 0 : player -> ((Number) amount.value(player)).doubleValue();
            ToIntFunction<HudPlayer> max = maximum == null ? null : player -> ((Number) maximum.value(player)).intValue();
            String raw = config == null ? "" : config.getAsString(max == null ? "stack" : "max-stack", "");
            int capacity;
            try {
                double value = Double.parseDouble(raw);
                capacity = Math.max(1, max == null ? (int) Math.ceil(value) : (int) value);
            } catch (NumberFormatException dynamic) {
                capacity = Math.min(32, this.remainingSlots());
            }
            return new Stacking(stack, max, capacity, image.getSpace(), image.getReversed());
        }

        private Pictures pictures(ImageElement source, double scale, int color, double opacity, Map<ImageElement, Pictures> compiled) {
            if (compiled.containsKey(source)) {
                Pictures previous = compiled.get(source);
                if (previous == null) {
                    throw new IllegalArgumentException("Circular image reference " + source.getId());
                }
                return previous;
            }
            compiled.put(source, null);
            List<Picture> frames = new ArrayList<>();
            if (source.getListener() != null) {
                frames.add(Picture.EMPTY);
            }
            for (NamedLoadedImage named : source.getImage()) {
                frames.add(this.picture(named.getImage(), scale * source.getScale(), color, opacity, true));
            }
            if (frames.isEmpty()) {
                frames.add(Picture.EMPTY);
            }
            Map<String, Pictures> children = new HashMap<>();
            source.getChildren().forEach((key, value) -> children.put(key, this.pictures(value, scale, color, opacity, compiled)));
            List<Child> rules = new ArrayList<>();
            if (source.getChildrenMapper() != null) {
                for (Pair<String, ConditionBuilder> pair : source.getChildrenMapper()) {
                    Pictures child = children.get(pair.getFirst());
                    if (child != null) {
                        rules.add(new Child(pair.getSecond().build(UpdateEvent.EMPTY)::invoke, child));
                    }
                }
            }
            Placeholder<?> key = source.getFollow() == null ? null : source.getFollow().build(UpdateEvent.EMPTY);
            Pictures pictures = new Pictures(List.copyOf(frames), source.getAnimationType() == AnimationType.PLAY_ONCE ? Animation.PLAY_ONCE : this.loop, key == null ? null : viewer -> key.value(viewer).toString(), Map.copyOf(children), List.copyOf(rules));
            compiled.put(source, pictures);
            return pictures;
        }

        private int width(Pictures pictures) {
            int width = 0;
            for (Picture picture : pictures.frames()) {
                width = Math.max(width, picture.width());
            }
            for (Pictures child : pictures.children().values()) {
                width = Math.max(width, this.width(child));
            }
            return width;
        }

        private Text text(
                GuiLocation gui,
                Position position,
                TextLayout text,
                @Nullable YamlObject config,
                @Nullable YamlObject section,
                double opacity
        ) {
            // BetterHud 先将各字库的位图高度取整。与 rendered 一致，使用最小有效行高作为标签字号。
            int nominal = Integer.MAX_VALUE;
            for (HudTextArray font : text.getSource().getArray()) {
                int height = (int) Math.round(font.getHeight() * text.getScale());
                if (height > 0) {
                    nominal = Math.min(nominal, height);
                }
            }
            double scale = nominal == Integer.MAX_VALUE ? 1 : nominal / 8.0;
            NumberFormatter numbers = null;
            if (!text.getDisableNumberFormat()) {
                TEquation equation = text.getNumberEquation();
                numbers = new NumberFormatter(equation == TEquation.Companion.getT() ? DoubleUnaryOperator.identity() : equation::evaluate, text.getNumberFormat());
            }
            Legacy legacy = Legacy.NONE;
            if (text.getUseLegacyFormat()) {
                legacy = text.getLegacySerializer() == SerializersKt.getLEGACY_SECTION() ? Legacy.SECTION
                        : (text.getLegacySerializer() == SerializersKt.getLEGACY_BOTH() ? Legacy.BOTH : Legacy.AMPERSAND);
            }
            BetterHudConfig.Source source = this.config.texts.get(text.getSource().getId());
            Map<Integer, Icon> icons = new HashMap<>();
            Map<String, Integer> codes = new HashMap<>();
            String pattern = text.getPattern();
            boolean dynamic = pattern.indexOf('[') >= 0 || pattern.indexOf(']') >= 0;
            int inline = 0;
            Matcher matcher = INLINE.matcher(pattern);
            while (matcher.find()) {
                inline++;
            }
            if ((inline != 0 || dynamic) && source != null && source.section().get("images") instanceof YamlObject images) {
                this.icons(
                        text,
                        source.assets(),
                        images,
                        icons,
                        codes,
                        opacity
                );
            }
            if (dynamic && (!icons.isEmpty() || inline > 0)) {
                inline = Math.max(4, inline);
            }
            Background background = this.background(text, opacity);
            this.reserve(Math.addExact(text.getLine(), inline), new BetterHudPack.Slot(
                    gui.getX(),
                    gui.getY(),
                    text.getLayer(),
                    BetterHudMapping.Kind.TEXT,
                    scale * position.scale().vertical(),
                    opacity
            ));
            int pictures = inline + (background == null ? 0 : text.getLine() * 3);
            if (pictures > 0) {
                int layer = background == null ? text.getLayer() : text.getLayer() - 1;
                this.reserve(pictures, new BetterHudPack.Slot(gui.getX(), gui.getY(), layer, BetterHudMapping.Kind.IMAGE, 1));
            }
            Options options = new Options(
                    Align.valueOf(text.getLineAlign().name()),
                    text.getLine(),
                    text.getSplitWidth(),
                    text.getLineWidth(),
                    text.getForceSplit(),
                    text.getSpace(),
                    inline,
                    background
            );
            BetterHudText layout = new BetterHudText(
                    Align.valueOf(text.getAlign().name()),
                    legacy,
                    numbers,
                    this.advance(text),
                    options,
                    Map.copyOf(icons),
                    BetterHudText.parser(Map.copyOf(codes))
            );
            int color = this.color(config);
            List<ColorRule> rules = this.rules(source == null ? null : source.section(), config, section);
            ToIntFunction<HudPlayer> style = target -> {
                for (int i = 0; i < rules.size(); i++) {
                    ColorRule rule = rules.get(i);
                    if (rule.condition.test(target)) {
                        return ImageUtils.multiplyColor(color, rule.color);
                    }
                }
                return color;
            };
            Function<HudPlayer, String> value;
            Content fixed = null;
            if (dynamic) {
                value = PlaceholderManagerImpl.INSTANCE.parse(pattern, text).invoke(UpdateEvent.EMPTY)::invoke;
            } else {
                String raw = this.unescape(pattern);
                value = player -> raw;
                if (rules.isEmpty()) {
                    fixed = layout.prepare(raw, color, null);
                }
            }
            return new Text(position, value, layout, style, fixed);
        }

        private String unescape(String pattern) {
            if (pattern.indexOf('/') < 0) {
                return pattern;
            }
            StringBuilder result = new StringBuilder(pattern.length());
            for (int i = 0; i < pattern.length(); i++) {
                if (pattern.charAt(i) == '/' && ++i >= pattern.length()) {
                    break;
                }
                result.append(pattern.charAt(i));
            }
            return result.toString();
        }

        private IntUnaryOperator advance(TextLayout layout) {
            Int2ObjectMap<TextScale> widths = layout.getSource().getCharWidth();
            double scale = layout.getScale();
            return code -> {
                if (code == ' ') {
                    return 4;
                }
                TextScale metric = widths.get(code);
                if (metric == null) {
                    // BetterHud 按当前布局的字宽表排版，缺字只占 1 像素字间距。
                    return 1;
                }
                return 1 + (int) Math.round(metric.getWidth() / metric.getHeight() * Math.round(metric.getHeight() * scale));
            };
        }

        private void icons(
                TextLayout layout,
                File assets,
                YamlObject images,
                Map<Integer, Icon> icons,
                Map<String, Integer> codes,
                double opacity
        ) {
            for (Map.Entry<Integer, ImageTextScale> entry : layout.getImageCharMap().entrySet()) {
                ImageTextScale scale = entry.getValue();
                if (!(images.get(scale.getName()) instanceof YamlObject image)) {
                    continue;
                }
                try {
                    Path root = assets.toPath().toRealPath();
                    Path path = root.resolve(image.getAsString("name", "")).toRealPath();
                    if (!path.startsWith(root)) {
                        throw new IOException("Icon outside BetterHud assets " + path);
                    }
                    BufferedImage raw = ImageIO.read(path.toFile());
                    LoadedImage loaded = raw == null ? null : ImagesKt.removeEmptyWidth(raw, 0, 0);
                    if (loaded == null) {
                        throw new IOException("Invalid BetterHud icon " + path);
                    }
                    ImageTextScale scaled = scale.times(layout.getScale()).times(layout.getEmoji().getScale());
                    int texture = this.texture(this.tint(loaded.getImage(), 0xffffff, opacity));
                    this.layerTextures.add(texture);
                    int height = scaled.getNormalizedHeight();
                    double bitmapWidth = loaded.getImage().getWidth() * ((double) height / loaded.getImage().getHeight());
                    Picture picture = new Picture(texture, scaled.getNormalizedWidth(), height, 0, bitmapWidth);
                    icons.put(entry.getKey(), new Icon(picture, scaled.getLocation().getY() + scaled.getAscent()));
                    codes.put(scale.getName(), entry.getKey());
                } catch (IOException | RuntimeException failure) {
                    this.warn("Skipping BetterHud icon " + scale.getName() + ". " + failure);
                }
            }
        }

        @Nullable
        private Background background(TextLayout text, double opacity) {
            HudBackground source = text.getBackground().getSource();
            if (source == null) {
                return null;
            }
            double scale = text.getBackground().getScale();
            double alpha = source.getLocation().getOpacity() * opacity;
            Picture body = this.picture(source.getBody(), scale, 0xffffff, alpha, false);
            if (body.width() < 1) {
                throw new IllegalArgumentException("Empty text background " + source.getId());
            }
            return new Background(this.picture(source.getLeft(), scale, 0xffffff, alpha, false), body, this.picture(source.getRight(), scale, 0xffffff, alpha, false), source.getLocation().getX(), source.getLocation().getY());
        }

        private int color(@Nullable YamlObject section) {
            return section == null ? 0xffffff : BetterHudTints.color(section.getAsString("color", "white"));
        }

        private List<ColorRule> rules(YamlObject... sections) {
            List<ColorRule> rules = new ArrayList<>();
            for (YamlObject section : sections) {
                if (section == null || !(section.get("color-overrides") instanceof YamlObject overrides)) {
                    continue;
                }
                // 两个插件的 Adventure 分别加载。从相同配置编译条件，不跨类加载器传递 TextColor。
                PlaceholderSource source = new PlaceholderSource.Impl(section);
                for (Map.Entry<String, YamlElement> entry : overrides) {
                    if (entry.getValue() instanceof YamlObject rule) {
                        rules.add(new ColorRule(YamlsKt.toConditions(rule, source).build(UpdateEvent.EMPTY)::invoke, this.color(rule)));
                    }
                }
            }
            return List.copyOf(rules);
        }

        private Picture picture(LoadedImage loaded, double scale, int color, double opacity, boolean cropped) {
            BufferedImage image = loaded.getImage();
            int id = this.texture(this.tint(image, color, opacity));
            this.layerTextures.add(id);
            int height = (int) Math.round(image.getHeight() * scale);
            double factor = (double) height / image.getHeight();
            return new Picture(id, image.getWidth() * factor, height, cropped ? (int) Math.round(loaded.getXOffset() * factor) : 0);
        }

        private BufferedImage tint(BufferedImage source, int color, double opacity) {
            BufferedImage texture = opacity == 1.0 ? source : ImagesKt.withOpacity(source, opacity);
            return color == 0xffffff ? texture : ImageUtils.multiplyColor(texture, color);
        }

        private void reserve(int count, BetterHudPack.Slot slot) {
            if (count < 1 || count > this.remainingSlots()) {
                throw new IllegalArgumentException("Requested " + count + " BetterHud slots with " + this.remainingSlots() + " remaining");
            }
            for (int i = 0; i < count; i++) {
                this.slots.add(slot);
            }
        }

        private void rollback(int slots, int textures) {
            this.slots.subList(slots, this.slots.size()).clear();
            this.textures.rollback(textures);
            this.layerTextures.removeIf(id -> id >= textures);
        }

        @Override
        public int texture(BufferedImage image) {
            return this.textures.add(image);
        }

        @Override
        public int slot(double guiX, double guiY, int layer) {
            int slot = this.slots.size();
            this.reserve(1, new BetterHudPack.Slot(guiX, guiY, layer, BetterHudMapping.Kind.IMAGE, 1));
            return slot;
        }

        @Override
        public int remainingSlots() {
            return BetterHudFrame.MAX_SLOTS - this.slots.size();
        }

        @Override
        public void warn(String warning) {
            this.logger.warn(warning);
        }
    }
}
