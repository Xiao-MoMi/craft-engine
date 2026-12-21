package net.momirealms.craftengine.bukkit.compatibility.papi;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.attribute.Attribute;
import net.momirealms.craftengine.core.attribute.AttributeManager;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.context.PlayerOptionalContext;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class AttributeExpansion extends PlaceholderExpansion {
    private final CraftEngine plugin;

    public AttributeExpansion(CraftEngine plugin) {
        this.plugin = plugin;
    }

    @NotNull
    @Override
    public String getIdentifier() {
        return "ceattr";
    }

    @NotNull
    @Override
    public String getAuthor() {
        return "XiaoMoMi";
    }

    @NotNull
    @Override
    public String getVersion() {
        return "1.0";
    }

    @Override
    public boolean persist() {
        return true;
    }

    // %ceattr_<mode>_<属性id>%，mode ∈ base / value / weapon
    // value 支持 +weapon 后缀：额外合并主手武器的 weapon 作用域贡献
    // 例：%ceattr_value+weapon_example:crit_chance%
    @Nullable
    @Override
    public String onPlaceholderRequest(Player bukkitPlayer, @NotNull String params) {
        if (bukkitPlayer == null) {
            return null;
        }
        int separator = params.indexOf('_');
        if (separator <= 0) {
            return null;
        }
        AttributeManager manager = this.plugin.attributeManager();
        Attribute attribute = manager.getAttribute(Key.ofCached(params.substring(separator + 1))).orElse(null);
        if (attribute == null) {
            return null;
        }
        BukkitServerPlayer player = BukkitAdaptor.adapt(bukkitPlayer);
        return switch (params.substring(0, separator)) {
            case "base" -> String.valueOf(attribute.baseValueSource().resolve(player));
            case "value" -> String.valueOf(effectiveValue(manager, player, attribute, false));
            case "value+weapon" -> String.valueOf(effectiveValue(manager, player, attribute, true));
            case "weapon" -> String.valueOf(weaponValue(manager, player, attribute));
            default -> null;
        };
    }

    private double effectiveValue(AttributeManager manager, BukkitServerPlayer player, Attribute attribute, boolean withWeapon) {
        // 派生属性：变量经本方法递归取值，武器贡献在叶子属性层合并
        if (attribute.derived() != null) {
            return attribute.derive(a -> effectiveValue(manager, player, a, withWeapon));
        }
        double value = manager.getAttributeValue(player, attribute);
        if (withWeapon) {
            value += weaponValue(manager, player, attribute);
        }
        return value;
    }

    private double weaponValue(AttributeManager manager, BukkitServerPlayer player, Attribute attribute) {
        if (attribute.derived() != null) {
            return attribute.derive(a -> weaponValue(manager, player, a));
        }
        Item mainHand = player.getItemInHand(InteractionHand.MAIN_HAND);
        return manager.getWeaponAttributeValue(mainHand, attribute, PlayerOptionalContext.of(player));
    }
}
