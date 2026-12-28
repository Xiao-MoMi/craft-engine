package net.momirealms.craftengine.bukkit.plugin.network.listener.game;

import net.momirealms.craftengine.bukkit.block.entity.SignEditor;
import net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.font.FontManager;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.network.IllegalCharacterProcessResult;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.ByteBufPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.ByteBufferPacketListener;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.StringUtils;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.minecraft.ChatFormattingProxy;

public final class SignUpdateListener implements ByteBufferPacketListener {
    public static final ByteBufferPacketListener INSTANCE = new SignUpdateListener();
    private static final int MAX_LINE_LENGTH = 384;

    private SignUpdateListener() {}

    @Override
    public void onPacketReceive(NetWorkUser user, ByteBufPacketEvent event) {
        BukkitServerPlayer player = (BukkitServerPlayer) user;
        SignEditor editor = player.signEditor();
        boolean filter = Config.filterSign() && !player.hasPermission(FontManager.BYPASS_SIGN);
        if (editor == null && !filter) {
            return;
        }
        FriendlyByteBuf buf = event.getBuffer();
        BlockPos pos = buf.readBlockPos();
        boolean custom = editor != null && editor.pos().equals(pos);
        if (custom) {
            event.setCancelled(true);
        } else if (!filter || !CraftEngine.instance().fontManager().isDefaultFontInUse()) {
            return;
        }
        int slot = VersionHelper.isOrAbove26_3 ? 0 : (buf.readBoolean() ? 1 : 0);
        String[] lines = new String[4];
        boolean changed = false;
        for (int i = 0; i < lines.length; ++i) {
            String line = buf.readUtf(MAX_LINE_LENGTH);
            if (custom && !line.isEmpty()) {
                line = StringUtils.stripControlCharacters(line);
                if (line.indexOf('§') >= 0) {
                    line = ChatFormattingProxy.INSTANCE.stripFormatting(line);
                }
            }
            if (filter && !line.isEmpty()) {
                IllegalCharacterProcessResult result = BukkitNetworkManager.instance().processIllegalCharacters(line);
                if (result.has()) {
                    line = result.text();
                    changed = true;
                }
            }
            lines[i] = line;
        }
        // Since 26.3, the side is a VarInt after the four lines.
        if (VersionHelper.isOrAbove26_3) {
            slot = buf.readVarInt();
        }
        if (custom) {
            editor.submit(slot, lines);
            return;
        }
        if (changed) {
            event.setChanged(true);
            buf.clear();
            buf.writeVarInt(event.packetID());
            buf.writeBlockPos(pos);
            if (!VersionHelper.isOrAbove26_3) {
                buf.writeBoolean(slot == 1);
            }
            for (String line : lines) {
                buf.writeUtf(line, MAX_LINE_LENGTH);
            }
            if (VersionHelper.isOrAbove26_3) {
                buf.writeVarInt(slot);
            }
        }
    }
}
