package net.momirealms.craftengine.bedrock.geyser.glyph;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.ClassFileVersion;
import net.bytebuddy.description.modifier.FieldManifestation;
import net.bytebuddy.description.modifier.Visibility;
import net.bytebuddy.implementation.FieldAccessor;
import net.bytebuddy.implementation.FixedValue;
import net.bytebuddy.implementation.MethodCall;
import net.bytebuddy.implementation.MethodDelegation;
import net.bytebuddy.implementation.bind.annotation.Argument;
import net.bytebuddy.matcher.ElementMatchers;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureComponentProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureTextComponentProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.LegacyComponentSerializerProxy;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.bedrock.text.FontGlyph;
import net.momirealms.craftengine.bedrock.text.InlineIcon;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.constructor.SConstructor2;
import net.momirealms.sparrow.reflection.constructor.matcher.ConstructorMatcher;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class GeyserGlyphSerializer {
    public static final String RESOLVED_FONT = "ce:resolved";
    private static final String DEFAULT_FONT = "minecraft:default";
    private static final SConstructor2 WRAPPER_CONSTRUCTOR = createConstructor();
    private final Object delegate;
    private final GeyserGlyphData glyphs;
    private final Int2IntMap defaultGlyphs;
    @Nullable
    private final GeyserChat chat;

    public GeyserGlyphSerializer(Object delegate, GeyserGlyphData glyphs, @Nullable GeyserChat chat) {
        this.delegate = delegate;
        this.glyphs = glyphs;
        this.defaultGlyphs = glyphs.replacements().get(DEFAULT_FONT);
        this.chat = chat;
    }

    public Object wrap() {
        return WRAPPER_CONSTRUCTOR.newInstance(this.delegate, this);
    }

    private static SConstructor2 createConstructor() {
        Class<?> wrapper = new ByteBuddy(ClassFileVersion.JAVA_V21)
                .subclass(Object.class)
                .implement(LegacyComponentSerializerProxy.CLASS)
                .name(GeyserGlyphSerializer.class.getName() + "$Generated")
                .defineField("delegate", LegacyComponentSerializerProxy.CLASS, Visibility.PRIVATE, FieldManifestation.FINAL)
                .defineField("glyphSerializer", GeyserGlyphSerializer.class, Visibility.PRIVATE, FieldManifestation.FINAL)
                .defineConstructor(Visibility.PUBLIC)
                .withParameters(LegacyComponentSerializerProxy.CLASS, GeyserGlyphSerializer.class)
                .intercept(MethodCall.invoke(SparrowClass.of(Object.class).getDeclaredConstructor(ConstructorMatcher.takeArguments(new Class<?>[0])))
                        .andThen(FieldAccessor.ofField("delegate").setsArgumentAt(0))
                        .andThen(FieldAccessor.ofField("glyphSerializer").setsArgumentAt(1)))
                .method(ElementMatchers.isAbstract())
                .intercept(MethodDelegation.toField("delegate"))
                .method(ElementMatchers.named("serialize").and(ElementMatchers.takesArguments(1)))
                .intercept(MethodDelegation.withDefaultConfiguration().filter(ElementMatchers.named("serialize")).toField("glyphSerializer"))
                .method(ElementMatchers.isToString())
                .intercept(FixedValue.value("CraftEngine glyph serializer"))
                .make()
                .load(GeyserGlyphSerializer.class.getClassLoader())
                .getLoaded();
        return SparrowClass.of(wrapper)
                .getSparrowConstructor(ConstructorMatcher.takeArguments(LegacyComponentSerializerProxy.CLASS, GeyserGlyphSerializer.class))
                .asm$2();
    }

    public String serialize(@Argument(0) Object source) {
        String locale = this.chat == null ? null : this.chat.locale();
        if (locale == null) {
            Object rewritten = this.glyphs.replacements().isEmpty() ? source : this.rewrite(source, DEFAULT_FONT, this.defaultGlyphs, null, null);
            return LegacyComponentSerializerProxy.INSTANCE.serialize(this.delegate, rewritten);
        }
        if (locale.isEmpty()) {
            Object rewritten = this.rewrite(source, DEFAULT_FONT, this.defaultGlyphs, null, Fallback.WITHOUT_PACK);
            return LegacyComponentSerializerProxy.INSTANCE.serialize(this.delegate, rewritten);
        }
        // 每个线程复用一个标志位，嵌套序列化结束后恢复外层的匹配结果。
        boolean[] match = this.chat.layoutMatch();
        boolean previous = match[0];
        match[0] = false;
        try {
            Object rewritten = this.rewrite(source, DEFAULT_FONT, this.defaultGlyphs, match, null);
            String legacy = LegacyComponentSerializerProxy.INSTANCE.serialize(this.delegate, rewritten);
            if (!match[0]) {
                return legacy;
            }
            String rendered = GeyserChatImages.render(this.glyphs, source, legacy, locale, this.chat.images());
            if (rendered != null) {
                return rendered;
            }
            // 原生序列化丢失字体信息，回退时从原组件区分同码的文字和图片。
            Object fallback = this.rewrite(source, DEFAULT_FONT, this.defaultGlyphs, null, new Fallback(GeyserInlineImages.MAX_SPACERS));
            return LegacyComponentSerializerProxy.INSTANCE.serialize(this.delegate, fallback);
        } finally {
            match[0] = previous;
        }
    }

    private Object rewrite(Object source, String inheritedFont, Int2IntMap inheritedGlyphs, @Nullable boolean[] match, @Nullable Fallback fallback) {
        AdventureComponentProxy component = AdventureComponentProxy.INSTANCE;
        Object ownFont = component.font(source);
        String font = ownFont == null ? inheritedFont : ownFont.toString();
        if (RESOLVED_FONT.equals(font)) {
            return source;
        }
        Object result = source;
        Int2IntMap glyphs = ownFont == null ? inheritedGlyphs : this.glyphs.replacements().get(font);
        boolean scan = fallback != null || (match != null && !match[0]);
        Int2ObjectMap<String> images = scan && fallback != Fallback.WITHOUT_PACK && this.chat.images() ? this.glyphs.images(font) : null;
        IntSet spaces = scan ? this.glyphs.chatSpaces(font) : null;
        if ((glyphs != null || images != null || spaces != null) && AdventureTextComponentProxy.CLASS.isInstance(source)) {
            String content = AdventureTextComponentProxy.INSTANCE.content(source);
            String rewritten = this.rewriteText(
                    content,
                    font,
                    glyphs,
                    images,
                    spaces,
                    match,
                    fallback
            );
            if (rewritten != null) {
                result = AdventureTextComponentProxy.INSTANCE.content(source, rewritten);
            }
        }
        // Geyser already expanded translations, so their text/arguments now retain ordinary font inheritance.
        List<Object> children = component.children(source);
        List<Object> rewrittenChildren = null;
        for (int i = 0, size = children.size(); i < size; i++) {
            Object child = children.get(i);
            Object rewritten = this.rewrite(child, font, glyphs, match, fallback);
            if (child != rewritten) {
                if (rewrittenChildren == null) {
                    rewrittenChildren = new ArrayList<>(children);
                }
                rewrittenChildren.set(i, rewritten);
            }
        }
        if (rewrittenChildren != null) {
            result = component.children(result, rewrittenChildren);
        }
        return result;
    }

    @Nullable
    private String rewriteText(
            String content,
            String font,
            @Nullable Int2IntMap glyphs,
            @Nullable Int2ObjectMap<String> images,
            @Nullable IntSet spaces,
            boolean @Nullable [] match,
            @Nullable Fallback fallback
    ) {
        StringBuilder rewritten = null;
        for (int offset = 0; offset < content.length();) {
            int codepoint = content.codePointAt(offset);
            int target = glyphs == null ? codepoint : glyphs.getOrDefault(codepoint, codepoint);
            int gap = 0;
            if ((images != null && images.containsKey(codepoint)) || (spaces != null && codepoint >= 0xe000 && spaces.contains(codepoint))) {
                if (match != null) {
                    // 匹配时先保留原码，整行排版时才能合并跨组件的正负位移和小数。
                    match[0] = true;
                    images = null;
                    spaces = null;
                } else if (fallback != null) {
                    gap = fallback.spacing(this.glyphs.font(font), codepoint);
                    if (gap < 0) {
                        target = -1;
                    }
                }
            }
            if ((target != codepoint || gap != 0) && rewritten == null) {
                rewritten = new StringBuilder(content.length()).append(content, 0, offset);
            }
            if (gap > 0) {
                ContainerTitleLayout.appendSpacers(rewritten, gap);
            } else if (rewritten != null && target >= 0) {
                rewritten.appendCodePoint(target);
            }
            offset += Character.charCount(codepoint);
        }
        return rewritten == null ? null : rewritten.toString();
    }

    private static final class Fallback {
        private static final Fallback WITHOUT_PACK = new Fallback(0);
        private int spacersLeft;

        private Fallback(int spacersLeft) {
            this.spacersLeft = spacersLeft;
        }

        private int spacing(FontData.Font face, int codepoint) {
            if (this == WITHOUT_PACK) {
                return -1;
            }
            FontGlyph glyph = face.glyph(codepoint);
            if (glyph != null && glyph.usesAtlas(codepoint)) {
                return 0;
            }
            // 各子组件共享整条消息的间距预算，耗尽后只跳过图片，保留后续正文。
            int gap = Math.clamp(Math.round(face.advance(codepoint, false)), 2, InlineIcon.OFFSET_BIAS);
            int count = Math.ceilDiv(gap, ContainerTitleLayout.MAX_SPACER);
            if (count > this.spacersLeft) {
                return -1;
            }
            this.spacersLeft -= count;
            return gap;
        }
    }
}
