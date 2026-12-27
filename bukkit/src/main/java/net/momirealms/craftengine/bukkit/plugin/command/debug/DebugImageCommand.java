package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.font.BitmapImage;
import net.momirealms.craftengine.core.font.Image;
import net.momirealms.craftengine.core.font.ReferenceImage;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;
import net.momirealms.craftengine.core.util.FormatUtils;
import net.momirealms.craftengine.core.util.Key;

import java.util.List;

public final class DebugImageCommand extends BukkitCommandFeature {

    public DebugImageCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().fontManager().cachedImagesSuggestions())
                .optional("row", NumberParser.integerParser(0))
                .optional("column", NumberParser.integerParser(0))
                .handler(context -> {
                    Key imageId = KeyUtils.namespacedKeyToKey(context.get("id"));
                    CommandSourceStack source = context.source();
                    Image image = plugin().fontManager().imageById(imageId).orElse(null);
                    if (image == null) {
                        source.sendMessage(DebugCommandOutput.error("Unknown image '" + imageId + "'"));
                        return;
                    }
                    if (image instanceof ReferenceImage referenceImage) {
                        int row = referenceImage.row();
                        int column = referenceImage.col();
                        Image referenced = referenceImage.image();
                        if (referenced instanceof BitmapImage bitmapImage) {
                            String value = referenced.id().asString() + ((row != 0 || column != 0) ? ":" + row + ":" + column : "");
                            sendResult(
                                    source,
                                    image,
                                    bitmapImage,
                                    value,
                                    row,
                                    column
                            );
                        } else {
                            source.sendMessage(DebugCommandOutput.error("Referenced image is not a bitmap"));
                        }
                    } else if (image instanceof BitmapImage bitmapImage) {
                        int row = context.getOrDefault("row", 0);
                        int column = context.getOrDefault("column", 0);
                        String value = bitmapImage.isValidCoordinate(row, column)
                                ? imageId.asString() + ((row != 0 || column != 0) ? ":" + row + ":" + column : "") // 自动最小化
                                : imageId.asString() + ":" + (row = 0) + ":" + (column = 0); // 因为是无效的所以说要强调告诉获取的是00
                        sendResult(
                                source,
                                image,
                                bitmapImage,
                                value,
                                row,
                                column
                        );
                    } else {
                        source.sendMessage(DebugCommandOutput.error("Image type is not supported by this command"));
                    }
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_image";
    }

    private static void sendResult(
            CommandSourceStack source,
            Image image,
            BitmapImage bitmapImage,
            String value,
            int row,
            int column
    ) {
        Component imageValue = Component.text(value, DebugCommandOutput.accentColor())
                .hoverEvent(image.componentAt(row, column).color(DebugCommandOutput.textColor()))
                .clickEvent(ClickEvent.suggestCommand(value));
        source.sendMessage(DebugCommandOutput.title("Bitmap Image"));
        source.sendMessage(DebugCommandOutput.value("Image", imageValue));
        source.sendMessage(DebugCommandOutput.value("Coordinates", row + ", " + column));
        source.sendMessage(DebugCommandOutput.section("Copy as"));
        source.sendMessage(getHelperInfo(bitmapImage, row, column));
    }

    private static TextComponent getHelperInfo(BitmapImage image, int row, int column) {
        String raw = new String(Character.toChars(image.codepointAt(row, column)));
        String font = image.font().toString();
        return Component.empty().children(List.of(
                Component.text("    "),
                DebugCommandOutput.copyable("[MiniMessage]", FormatUtils.miniMessageFont(raw, font)),
                Component.text("  "),
                DebugCommandOutput.copyable("[MineDown]", FormatUtils.mineDownFont(raw, font)),
                Component.text("  "),
                DebugCommandOutput.copyable("[RAW]", "{\"text\":\"" + raw + "\",\"font\":\"" + font + "\"}")
        ));
    }
}
