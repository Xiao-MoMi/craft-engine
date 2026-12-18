package net.momirealms.craftengine.bukkit.compatibility.papi;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.momirealms.craftengine.core.font.OffsetFont;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.FormatUtils;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class ShiftExpansion extends PlaceholderExpansion {
    private final CraftEngine plugin;

    public ShiftExpansion(CraftEngine plugin) {
        this.plugin = plugin;
    }

    @Override
    @NotNull
    public String getIdentifier() {
        return "shift";
    }

    @Override
    @NotNull
    public String getAuthor() {
        return "XiaoMoMi";
    }

    @Override
    @NotNull
    public String getVersion() {
        return "1.0";
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    @Nullable
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        OffsetFont offsets = this.plugin.fontManager().offsetFont();
        try {
            int separator = params.indexOf('_');
            if (separator < 0) {
                return offsets.createOffset(params, FormatUtils::miniMessageFont);
            }
            String amount = params.substring(separator + 1);
            return switch (params.substring(0, separator)) {
                case "mini", "minimessage", "mm" -> offsets.createOffset(amount, FormatUtils::miniMessageFont);
                case "md", "minedown" -> offsets.createOffset(amount, FormatUtils::mineDownFont);
                case "raw" -> offsets.createOffset(amount, (raw, font) -> raw);
                default -> null;
            };
        } catch (NumberFormatException e) {
            return null;
        }
    }
}

