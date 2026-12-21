package net.momirealms.craftengine.bedrock.geyser.title;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping.Glyph;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping.Group;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping.Kind;
import org.jetbrains.annotations.Nullable;

final class BetterHudHeadRun {
    private enum Step {
        BODY, GAP, OVERLAY, OVERLAY_GAP
    }

    private Int2ObjectMap<Glyph> font;
    private Glyph first;
    private Glyph row;
    private int x;
    private int count;
    private Step step;

    boolean active() {
        return this.font != null;
    }

    void reset() {
        this.font = null;
    }

    Glyph first() {
        return this.first;
    }

    int x() {
        return this.x;
    }

    boolean accept(Int2ObjectMap<Glyph> font, Glyph glyph, @Nullable Group group, int cursor) {
        // 同一张脸的颜色可拆成任意数量的组件。只在完整消费 64 个主层像素及其间距后输出一个槽。
        boolean pixel = group != null && group.kind() == Kind.HEAD;
        if (this.font != font) {
            this.reset();
            if (!pixel) {
                return false;
            }
            this.font = font;
            this.first = glyph;
            this.x = (int) Math.round((cursor - group.pivotX()) * group.scaleX() + group.pivotX());
            this.count = 0;
            this.step = Step.BODY;
        }
        int size = this.first.advance() - 1;
        if (this.step == Step.BODY) {
            if (!pixel || glyph.group() != this.first.group() || glyph.advance() != this.first.advance()) {
                this.reset();
                return false;
            }
            if (this.count % 8 == 0) {
                double y = this.first.y() + this.count / 8.0 * size * group.scale();
                if (Math.abs(glyph.y() - y) > 1) {
                    this.reset();
                    return false;
                }
                this.row = glyph;
            } else if (glyph != this.row) {
                this.reset();
                return false;
            }
            this.step = Step.GAP;
        } else if (this.step == Step.OVERLAY) {
            if (!pixel || glyph.advance() != this.first.advance()) {
                this.reset();
                return false;
            }
            this.step = Step.OVERLAY_GAP;
        } else if (group != null) {
            this.reset();
        } else if (this.step == Step.GAP && glyph.advance() == -size - 1) {
            this.step = Step.OVERLAY;
        } else {
            this.count++;
            int gap = this.count < 64 && this.count % 8 == 0 ? -8 * size - 1 : -1;
            if (glyph.advance() != gap) {
                this.reset();
            } else if (this.count == 64) {
                this.reset();
                return true;
            } else {
                this.step = Step.BODY;
            }
        }
        return false;
    }
}
