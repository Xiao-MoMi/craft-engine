package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import com.google.common.base.Utf8;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudText.Background;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudText.Part;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class BetterHudTextLine {
    final List<Part> parts = new ArrayList<>();
    int bytes;
    int width;
    int total;
    int fill;

    void flush(int x, StringBuilder label) {
        if (!label.isEmpty()) {
            int length = Utf8.encodedLength(label);
            this.parts.add(new Part(x, label.toString(), length, null));
            this.bytes += length;
            label.setLength(0);
        }
    }

    int finish(@Nullable Background background) {
        if (background == null) {
            this.total = this.width;
        } else {
            int step = background.body().width();
            this.fill = Math.max(0, Math.ceilDiv(this.width, step) * step);
            this.total = background.x() + background.left().width() + this.fill + background.right().width();
        }
        return this.total;
    }
}
