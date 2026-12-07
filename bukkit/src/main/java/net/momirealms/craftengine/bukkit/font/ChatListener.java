package net.momirealms.craftengine.bukkit.font;

import io.papermc.paper.event.player.AsyncChatCommandDecorateEvent;
import io.papermc.paper.event.player.AsyncChatDecorateEvent;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.core.font.EmojiUseCase;
import net.momirealms.craftengine.core.font.FontManager;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.AdventureHelper;
import net.momirealms.craftengine.proxy.paper.event.player.AsyncChatDecorateEventProxy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class ChatListener implements Listener {
    private final BukkitFontManager manager;

    public ChatListener(BukkitFontManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    @SuppressWarnings("UnstableApiUsage")
    public void onChat(AsyncChatDecorateEvent event) {
        this.processChatEvent(event, EmojiUseCase.CHAT, Config.filterChat(), FontManager.BYPASS_CHAT);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    @SuppressWarnings("UnstableApiUsage")
    public void onChatCommand(AsyncChatCommandDecorateEvent event) {
        this.processChatEvent(event, EmojiUseCase.COMMAND, Config.filterCommand(), FontManager.BYPASS_COMMAND);
    }

    @SuppressWarnings("UnstableApiUsage")
    private void processChatEvent(AsyncChatDecorateEvent event, EmojiUseCase useCase, boolean filterEnabled, String bypassPermission) {
        Player player = event.player();
        if (player == null) {
            return;
        }
        boolean filter = filterEnabled && !player.hasPermission(bypassPermission);
        int limit = Config.allowEmojiChat() ? Config.maxEmojisPerParse() : 0;
        if (!filter && limit <= 0) {
            return;
        }
        Object current = AsyncChatDecorateEventProxy.INSTANCE.getResult(event);
        Component original = AdventureHelper.jsonElementToComponent(ComponentUtils.paperAdventureToJsonElement(current));
        Component rendered = this.manager.processPlayerText(original, BukkitAdaptor.adapt(player), limit, useCase, filter);
        if (rendered != original) {
            AsyncChatDecorateEventProxy.INSTANCE.setResult(event, ComponentUtils.adventureToPaperAdventure(rendered));
        }
    }
}
