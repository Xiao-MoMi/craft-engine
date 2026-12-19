package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bedrock.text.ContainerTitleCodec;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.Align;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.Content;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.Offset;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.Scale;

final class BetterHudTextLabel implements Content {
    private final Align align;
    private int width;
    private int bytes;
    private String value;

    BetterHudTextLabel(Align align) {
        this.align = align;
    }

    void set(String text, int width) {
        this.width = width;
        this.bytes = ContainerTitleCodec.utf8Length(text, 0);
        this.value = text;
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
        if (this.bytes > frame.remainingBytes()) {
            throw new IllegalArgumentException("Text exceeds the remaining BetterHud frame budget");
        }
        int left = align.shift(width - this.width) - this.align.shift(this.width);
        frame.text(slot, x + scale.positionX(left, offset), y, this.value, this.bytes);
    }
}
