package net.momirealms.craftengine.bukkit.block.entity;

import io.netty.buffer.Unpooled;
import net.momirealms.craftengine.bukkit.block.behavior.SignBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.RegistryUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.ListTag;
import net.momirealms.sparrow.nbt.StringTag;

public final class SignEditor {
    private static final int SIGN = RegistryUtils.blockEntityTypeId("minecraft:sign");
    private static final int HANGING_SIGN = RegistryUtils.blockEntityTypeId("minecraft:hanging_sign");
    private static final String[] EMPTY_LINES = {"", "", "", ""};
    private final BukkitServerPlayer player;
    private final SignBlockEntityController controller;
    private final boolean front;
    private boolean submitted;

    private SignEditor(BukkitServerPlayer player, SignBlockEntityController controller, boolean front) {
        this.player = player;
        this.controller = controller;
        this.front = front;
    }

    public static void open(BukkitServerPlayer player, SignBlockEntityController controller, boolean front) {
        if (player.isFakePlayer() || !player.canInteractWithBlock(controller.blockEntity().pos, 4.0)) {
            return;
        }
        if (controller.editor != null || player.signEditor() != null) {
            return;
        }
        SignEditor editor = new SignEditor(player, controller, front);
        controller.editor = editor;
        player.signEditor(editor);
        editor.sendText(controller.lines(front), false);
        FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer(14));
        packet.writeVarInt(BukkitNetworkManager.PACKET_IDS.clientboundOpenSignEditorPacket());
        packet.writeBlockPos(editor.pos());
        if (VersionHelper.isOrAbove26_3) {
            packet.writeVarInt(front ? 1 : 0);
        } else {
            packet.writeBoolean(front);
        }
        player.sendByteBufPacket(packet, true);
    }

    public BlockPos pos() {
        return this.controller.blockEntity().pos;
    }

    public void submit(int slot, String[] lines) {
        if (this.submitted || slot != (this.front ? 1 : 0)) {
            return;
        }
        this.submitted = true;
        this.player.plugin().scheduler().platform().run(() -> {
            if (this.player.signEditor() != this || this.controller.editor != this) {
                return;
            }
            BlockEntity blockEntity = this.controller.blockEntity();
            try {
                this.clearPreview();
                if (SignBlockBehavior.canEdit(this.player, blockEntity) && this.player.canInteractWithBlock(blockEntity.pos, 4.0)
                        && blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos, false) == blockEntity) {
                    this.controller.setLines(this.front, lines);
                }
            } finally {
                this.close();
            }
        }, this::close, this.player);
    }

    public void checkDistance() {
        if (!this.player.canInteractWithBlock(this.pos(), 4.0)) {
            this.clearPreview();
            this.close();
        }
    }

    static void close(SignBlockEntityController controller) {
        SignEditor editor = controller.editor;
        if (editor != null) {
            editor.close();
        }
    }

    public synchronized void close() {
        if (this.player.signEditor() == this) {
            this.player.signEditor(null);
        }
        if (this.controller.editor == this) {
            this.controller.editor = null;
        }
    }

    private void clearPreview() {
        // 原版编辑界面会就地改写客户端告示牌，只给编辑者清除临时文字。
        BlockEntity blockEntity = this.controller.blockEntity();
        if (blockEntity.isValid() && this.player.isOnline() && this.player.world().storageWorld() == blockEntity.world) {
            this.sendText(EMPTY_LINES, true);
        }
    }

    private void sendText(String[] lines, boolean flush) {
        ListTag messages = new ListTag();
        for (String line : lines) {
            messages.add(new StringTag(VersionHelper.isOrAbove1_21_5 ? line : GsonHelper.get().toJson(line)));
        }
        CompoundTag side = new CompoundTag();
        side.put("messages", messages);
        CompoundTag tag = new CompoundTag();
        tag.put(this.front ? "front_text" : "back_text", side);
        FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer());
        packet.writeVarInt(BukkitNetworkManager.PACKET_IDS.clientboundBlockEntityDataPacket());
        packet.writeBlockPos(this.pos());
        packet.writeVarInt(this.controller.behavior.hanging() ? HANGING_SIGN : SIGN);
        packet.writeNbt(tag, !VersionHelper.isOrAbove1_20_2);
        this.player.sendByteBufPacket(packet, flush);
    }
}
