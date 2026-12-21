package net.momirealms.craftengine.bukkit.plugin.network.listener.game;

import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.font.FontManager;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.ByteBufPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.ByteBufferPacketListener;
import net.momirealms.craftengine.core.util.CharacterUtils;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.Pair;
import net.momirealms.craftengine.core.util.VersionHelper;

import java.util.ArrayList;
import java.util.List;

public final class EditBookListener implements ByteBufferPacketListener {
    public static final ByteBufferPacketListener INSTANCE = new EditBookListener();
    private static final int MAX_PAGES = VersionHelper.isOrAbove1_21_2 ? 100 : 200;
    private static final int MAX_PAGE_LENGTH = VersionHelper.isOrAbove1_21_2 ? 1024 : 8192;
    private static final int MAX_TITLE_LENGTH = VersionHelper.isOrAbove1_21_2 ? 32 : 128;

    private EditBookListener() {}

    @Override
    public void onPacketReceive(NetWorkUser user, ByteBufPacketEvent event) {
        if (!Config.filterBook()) {
            return;
        }
        FontManager manager = CraftEngine.instance().fontManager();
        if (!manager.isDefaultFontInUse()) {
            return;
        }
        // check bypass
        if (((BukkitServerPlayer) user).hasPermission(FontManager.BYPASS_BOOK)) {
            return;
        }

        FriendlyByteBuf buf = event.getBuffer();
        int slot = buf.readVarInt();
        List<String> pages = buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MAX_PAGES), b -> b.readUtf(MAX_PAGE_LENGTH));
        String title = buf.readNullable(b -> b.readUtf(MAX_TITLE_LENGTH));

        boolean changed = false;

        if (title != null) {
            Pair<Boolean, String> result = processClientString(title, manager);
            if (result.left()) {
                title = result.right();
                changed = true;
            }
        }

        for (int i = 0; i < pages.size(); i++) {
            String page = pages.get(i);
            Pair<Boolean, String> result = processClientString(page, manager);
            if (result.left()) {
                pages.set(i, result.right());
                changed = true;
            }
        }

        if (changed) {
            event.setChanged(true);
            buf.clear();
            buf.writeVarInt(event.packetID());
            buf.writeVarInt(slot);
            buf.writeCollection(pages, (b, page) -> b.writeUtf(page, MAX_PAGE_LENGTH));
            buf.writeNullable(title, (b, value) -> b.writeUtf(value, MAX_TITLE_LENGTH));
        }
    }

    private static Pair<Boolean, String> processClientString(String original, FontManager manager) {
        if (original.isEmpty()) {
            return Pair.of(false, original);
        }
        int[] codepoints = CharacterUtils.charsToCodePoints(original.toCharArray());
        int[] newCodepoints = new int[codepoints.length];
        boolean hasIllegal = false;
        for (int i = 0; i < codepoints.length; i++) {
            int codepoint = codepoints[i];
            if (manager.isIllegalCodepoint(codepoint)) {
                newCodepoints[i] = '*';
                hasIllegal = true;
            } else {
                newCodepoints[i] = codepoint;
            }
        }
        return hasIllegal ? Pair.of(true, new String(newCodepoints, 0, newCodepoints.length)) : Pair.of(false, original);
    }
}
