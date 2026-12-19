package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.*;

import java.util.List;

final class BetterHudImageStack implements Content {
    private final Picture[] pictures;
    private int count;
    private int width;
    private int offset;
    private int gap;

    BetterHudImageStack(int capacity) {
        this.pictures = new Picture[capacity];
    }

    void update(List<Picture> frames, Stacking stack, int count, double amount, int origin) {
        this.count = count;
        this.width = 0;
        this.gap = stack.space() - 1;
        int pixel = 0;
        for (int i = 0; i < count; i++) {
            int index = stack.reversed() ? count - i - 1 : i;
            long step = Math.round((amount - index - 0.1) * frames.size());
            Picture picture = frames.get(Math.clamp(step, 0, frames.size() - 1));
            this.pictures[i] = picture;
            this.width += this.gap + picture.width();
            int candidate = picture == Picture.EMPTY ? 0 : origin + picture.xOffset();
            if (Math.abs(candidate) >= Math.abs(pixel)) {
                pixel = candidate;
            }
        }
        this.offset = pixel - origin;
    }

    @Override
    public void draw(
            BetterHudFrame frame,
            int slot,
            int x,
            int y,
            Align align,
            int width,
            Scale scale,
            Offset offset
    ) {
        int left = this.offset + align.shift(width - this.width);
        for (int i = 0; i < this.count; i++) {
            Picture picture = this.pictures[i];
            left += this.gap;
            frame.image(
                    slot + i,
                    x + scale.positionX(left, offset),
                    y,
                    picture.drawWidth(scale),
                    scale.y(picture.height()),
                    offset.texture(picture.texture())
            );
            left += picture.width();
        }
    }
}
