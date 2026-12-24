package net.momirealms.craftengine.bedrock.geyser.text;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.GuiTitlePart.Shadow;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphSerializer;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.*;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GeyserTextParts {
    private static final Object RESOLVED_FONT = AdventureKeyProxy.INSTANCE.key(GeyserGlyphSerializer.RESOLVED_FONT);
    private static final int INHERITED_COLOR = -1;
    private static final int DEFAULT_MENU_COLOR = 0x404040;

    private GeyserTextParts() {
    }

    public static Object resolvedText(String text) {
        AdventureComponentProxy proxy = AdventureComponentProxy.INSTANCE;
        return proxy.font(proxy.text(text), RESOLVED_FONT);
    }

    public static boolean isTranslatable(@Nullable Object component) {
        if (component == null) {
            return false;
        }
        if (AdventureTranslatableComponentProxy.CLASS.isInstance(component)) {
            return true;
        }
        List<?> children = AdventureComponentProxy.INSTANCE.children(component);
        for (int i = 0; i < children.size(); i++) {
            if (isTranslatable(children.get(i))) {
                return true;
            }
        }
        return false;
    }

    public static Object nativeContainerTitle(List<GuiTitlePart> parts, ContainerTitleLayout layout) {
        AdventureComponentProxy proxy = AdventureComponentProxy.INSTANCE;
        List<Object> children = new ArrayList<>(parts.size());
        for (GuiTitlePart part : parts) {
            String text = layout.nativeTitleText(part);
            if (!text.isEmpty()) {
                children.add(component(part, text, AdventureKeyProxy.INSTANCE.key(part.font())));
            }
        }
        return proxy.children(proxy.text(""), children);
    }

    public static String serializeLayer(List<ContainerTitleLayout.Run> layer, List<GuiTitlePart> parts, String locale) {
        return serializeLayer(layer, parts, locale, null);
    }

    public static String serializeLayer(List<ContainerTitleLayout.Run> layer, List<GuiTitlePart> parts, String locale, @Nullable Map<ContainerTitleLayout.Run, String> serialized) {
        if (layer.size() == 1) {
            ContainerTitleLayout.Run run = layer.getFirst();
            return run.part() < 0 ? "§r" + run.text() : serializeRun(run, parts, locale, serialized);
        }
        StringBuilder text = new StringBuilder();
        for (ContainerTitleLayout.Run run : layer) {
            if (run.part() < 0) {
                // 间距字符不继承文本装饰，尤其不能受粗体的额外宽度影响
                text.append("§r").append(run.text());
            } else {
                text.append(serializeRun(run, parts, locale, serialized));
            }
        }
        return text.toString();
    }

    private static String serializeRun(ContainerTitleLayout.Run run, List<GuiTitlePart> parts, String locale, @Nullable Map<ContainerTitleLayout.Run, String> serialized) {
        // 仅复用同一行、同一原片段且映射后文字完全相同的结果。重排拆开的文字仍需单独序列化。
        String text = serialized == null ? null : serialized.get(run);
        return text == null ? serializePart(parts.get(run.part()), run.text(), locale) : text;
    }

    public static String serializePart(GuiTitlePart part, String text, String locale) {
        return MessageTranslatorProxy.INSTANCE.convertMessage(resolvedPart(part, text), locale);
    }

    private static Object resolvedPart(GuiTitlePart part, String text) {
        int color = part.color() == INHERITED_COLOR ? DEFAULT_MENU_COLOR : part.color();
        return component(part, text, RESOLVED_FONT, color);
    }

    public static String serializeParts(List<GuiTitlePart> parts, String locale) {
        if (parts.isEmpty()) {
            return "";
        }
        if (parts.size() == 1) {
            GuiTitlePart part = parts.getFirst();
            return MessageTranslatorProxy.INSTANCE.convertMessage(component(part, part.text(), AdventureKeyProxy.INSTANCE.key(part.font())), locale);
        }
        List<Object> children = new ArrayList<>(parts.size());
        for (GuiTitlePart part : parts) {
            children.add(component(part, part.text(), AdventureKeyProxy.INSTANCE.key(part.font())));
        }
        AdventureComponentProxy proxy = AdventureComponentProxy.INSTANCE;
        return MessageTranslatorProxy.INSTANCE.convertMessage(proxy.children(proxy.text(""), children), locale);
    }

    private static Object component(GuiTitlePart part, String text, Object font) {
        return component(part, text, font, part.color());
    }

    private static Object component(GuiTitlePart part, String text, Object font, int color) {
        AdventureComponentProxy proxy = AdventureComponentProxy.INSTANCE;
        Object component = proxy.text(text);
        if (color != INHERITED_COLOR) {
            component = proxy.color(component, AdventureTextColorProxy.INSTANCE.color(color));
        }
        component = proxy.font(component, font);
        if (part.decorations() == 0) {
            return component;
        }
        // 将片段的装饰位标记还原为 Adventure 样式，再交给 Geyser 序列化
        for (Object decoration : AdventureTextDecorationProxy.VALUES) {
            if ((part.decorations() & decorationFlag(decoration)) != 0) {
                component = proxy.decorate(component, decoration);
            }
        }
        return component;
    }

    private static int decorationFlag(Object decoration) {
        return switch (((Enum<?>) decoration).name()) {
            case "OBFUSCATED" -> 1;
            case "BOLD" -> 2;
            case "STRIKETHROUGH" -> 4;
            case "UNDERLINED" -> 8;
            case "ITALIC" -> 16;
            default -> 0;
        };
    }

    private static int decorations(int inherited, Map<?, ?> states) {
        // Adventure 按位保存装饰状态，直接查枚举可避免为每个文字组件展开 entrySet。
        int result = inherited;
        for (Object decoration : AdventureTextDecorationProxy.VALUES) {
            Enum<?> state = (Enum<?>) states.get(decoration);
            if (state != null) {
                switch (state.name()) {
                    case "TRUE" -> result |= decorationFlag(decoration);
                    case "FALSE" -> result &= ~decorationFlag(decoration);
                }
            }
        }
        return result;
    }

    @Nullable
    public static List<GuiTitlePart> collectTitle(Object component, String locale) {
        List<GuiTitlePart> parts = new ArrayList<>();
        return collectParts(
                component,
                "minecraft:default",
                0xffffff,
                0,
                parts,
                locale
        ) ? parts : null;
    }

    public static boolean collectParts(
            Object component,
            String inheritedFont,
            int inheritedColor,
            int inheritedDecorations,
            List<GuiTitlePart> parts,
            String locale
    ) {
        GuiTitlePart.Builder builder = new GuiTitlePart.Builder(parts);
        boolean complete = collectParts(
                component,
                inheritedFont,
                inheritedColor,
                inheritedDecorations,
                Shadow.DEFAULT,
                builder::appendFormatted,
                locale,
                true
        );
        builder.finish();
        return complete;
    }

    public static boolean collectDisplayParts(Object component, List<GuiTitlePart> parts, String locale) {
        // Java 在每个组件起点恢复其样式。先保留边界，避免 § 格式延续到相邻组件。
        return collectParts(
                component,
                "minecraft:default",
                0xffffff,
                0,
                Shadow.DEFAULT,
                (font, text, color, decorations, shadow) -> parts.add(new GuiTitlePart(font, text, color, decorations, shadow)),
                locale,
                false
        );
    }

    public static boolean collectHud(Object component, PartSink sink, String locale) {
        return collectParts(
                component,
                "minecraft:default",
                0xffffff,
                0,
                Shadow.DEFAULT,
                sink,
                locale,
                true
        );
    }

    public static final class MenuParts implements PartSink {
        private static final Pattern ARGUMENT = Pattern.compile("%(?:(\\d+)\\$)?s");
        private final GuiTitlePart.Builder builder = new GuiTitlePart.Builder(new ObjectArrayList<>(4));
        private final ContainerTitleLayout layout;
        private boolean expanding;
        private boolean needsMapping;
        private GuiTitlePart lastPart;
        private Object styledText;

        public MenuParts(ContainerTitleLayout layout) {
            this.layout = layout;
        }

        @Nullable
        public List<GuiTitlePart> collect(Object component, String locale) {
            boolean complete = collectParts(
                    component,
                    "minecraft:default",
                    INHERITED_COLOR,
                    0,
                    Shadow.DEFAULT,
                    this,
                    locale,
                    true
            );
            return complete ? this.builder.finish() : null;
        }

        public boolean needsMapping() {
            return this.needsMapping;
        }

        public String serializeLayer(List<ContainerTitleLayout.Run> layer, List<GuiTitlePart> parts, String locale) {
            if (layer.size() != 1 || layer.getFirst().part() < 0) {
                return GeyserTextParts.serializeLayer(layer, parts, locale);
            }
            // 字宽未知的文字会拆成单字层。同次开窗内，来自同一片段的文字只需替换内容。
            ContainerTitleLayout.Run run = layer.getFirst();
            GuiTitlePart part = parts.get(run.part());
            if (part != this.lastPart) {
                this.styledText = resolvedPart(part, run.text());
                this.lastPart = part;
            } else {
                this.styledText = AdventureTextComponentProxy.INSTANCE.content(this.styledText, run.text());
            }
            return MessageTranslatorProxy.INSTANCE.convertMessage(this.styledText, locale);
        }

        @Override
        public void append(String font, String text, int color, int decorations, Shadow shadow) {
            if (this.expanding && !this.needsMapping && this.layout.hasMappedGlyph(font, text)) {
                this.needsMapping = true;
            }
            this.builder.appendFormatted(font, text, color, decorations, shadow);
        }

        private boolean collectUntranslated(
                Object component,
                String font,
                int color,
                int decorations,
                Shadow shadow,
                String locale
        ) {
            // Geyser 会在最后一次序列化时展开未知键里的占位符。提前按相同顺序读取参数，保留字体和样式。
            String key = AdventureTranslatableComponentProxy.INSTANCE.key(component);
            if (key.indexOf('%') < 0) {
                this.append(font, key, color, decorations, shadow);
                return true;
            }
            List<?> arguments = AdventureTranslatableComponentProxy.INSTANCE.arguments(component);
            Matcher matcher = ARGUMENT.matcher(key);
            int start = 0;
            int next = 0;
            while (matcher.find()) {
                if (matcher.start() > start) {
                    this.append(font, key.substring(start, matcher.start()), color, decorations, shadow);
                }
                start = matcher.end();
                int index;
                if (matcher.start(1) < 0) {
                    index = next++;
                } else {
                    try {
                        index = Integer.parseInt(key, matcher.start(1), matcher.end(1), 10) - 1;
                    } catch (NumberFormatException ignored) {
                        continue;
                    }
                }
                if (index < 0 || index >= arguments.size()) {
                    continue;
                }
                Object argument = AdventureComponentLikeProxy.INSTANCE.asComponent(arguments.get(index));
                if (!collectParts(
                        argument,
                        font,
                        color,
                        decorations,
                        shadow,
                        this,
                        locale,
                        true
                )) {
                    return false;
                }
            }
            if (start < key.length()) {
                this.append(font, key.substring(start), color, decorations, shadow);
            }
            return true;
        }
    }

    @FunctionalInterface
    public interface PartSink {
        default boolean needsStyle() {
            return true;
        }

        default boolean skip(Object font) {
            return false;
        }

        default void translated() {
        }

        void append(String font, String text, int color, int decorations, Shadow shadow);
    }

    private static boolean collectParts(
            Object component,
            String inheritedFont,
            int inheritedColor,
            int inheritedDecorations,
            Shadow inheritedShadow,
            PartSink parts,
            String locale,
            boolean hud
    ) {
        AdventureComponentProxy proxy = AdventureComponentProxy.INSTANCE;
        // 当前组件显式设置的样式覆盖父级；未设置的样式继续继承
        Object ownFont = proxy.font(component);
        if (ownFont != null && parts.skip(ownFont)) {
            return true;
        }
        String font = ownFont == null ? inheritedFont : ownFont.toString();
        int color = inheritedColor;
        int decorations = inheritedDecorations;
        Shadow shadow = inheritedShadow;
        if (parts.needsStyle()) {
            Object style = proxy.style(component);
            Object ownColor = AdventureStyleProxy.INSTANCE.color(style);
            if (ownColor != null) {
                color = AdventureTextColorProxy.INSTANCE.value(ownColor);
            }
            decorations = decorations(inheritedDecorations, AdventureStyleProxy.INSTANCE.decorations(style));
            if (hud) {
                Object ownShadow = AdventureStyleProxy.INSTANCE.shadowColor(style);
                if (ownShadow != null) {
                    shadow = AdventureShadowColorProxy.INSTANCE.value(ownShadow) == 0 ? Shadow.OFF : Shadow.ON;
                }
            }
        }
        if (AdventureTextComponentProxy.CLASS.isInstance(component)) {
            String content = AdventureTextComponentProxy.INSTANCE.content(component);
            if (!content.isEmpty()) {
                parts.append(font, content, color, decorations, shadow);
            }
        } else if (AdventureTranslatableComponentProxy.CLASS.isInstance(component)) {
            if (!hud && !AdventureTranslatableComponentProxy.INSTANCE.arguments(component).isEmpty()) {
                return false;
            }
            // 只翻译当前节点，子组件留到下方逐个检查，避免绕过带参数翻译的限制
            parts.translated();
            MenuParts menu = parts instanceof MenuParts sink ? sink : null;
            // 渲染器已递归翻译参数，嵌套参数只需展开剩余的占位符。
            boolean expanding = menu != null && menu.expanding;
            Object translated = expanding ? component : AdventureTranslationRendererProxy.INSTANCE.render(MessageTranslatorProxy.INSTANCE.renderer(), proxy.children(component, List.of()), locale);
            if (menu != null && AdventureTranslatableComponentProxy.CLASS.isInstance(translated)) {
                menu.expanding = true;
                if (!menu.collectUntranslated(
                        translated,
                        font,
                        color,
                        decorations,
                        shadow,
                        locale
                )) {
                    return false;
                }
                menu.expanding = expanding;
            } else if (!AdventureTextComponentProxy.CLASS.isInstance(translated) || !collectParts(
                    translated,
                    font,
                    color,
                    decorations,
                    shadow,
                    parts,
                    locale,
                    hud
            )) {
                return false;
            }
        } else if (hud && AdventureScoreComponentProxy.CLASS.isInstance(component)) {
            // 空 score 可以包住整条 HUD。它的子组件继承这里的字体、颜色和阴影
            String value = AdventureScoreComponentProxy.INSTANCE.value(component);
            if (value != null && !value.isEmpty()) {
                return false;
            }
        } else {
            return false;
        }
        // 保持父文本在前、子文本在后的顺序；任一节点不支持就放弃整个标题的转换
        List<?> children = proxy.children(component);
        for (int i = 0, size = children.size(); i < size; i++) {
            Object child = children.get(i);
            if (!collectParts(
                    child,
                    font,
                    color,
                    decorations,
                    shadow,
                    parts,
                    locale,
                    hud
            )) {
                return false;
            }
        }
        return true;
    }
}
