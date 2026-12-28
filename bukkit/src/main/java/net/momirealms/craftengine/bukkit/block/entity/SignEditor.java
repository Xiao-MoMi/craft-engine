package net.momirealms.craftengine.bukkit.block.entity;

import net.momirealms.craftengine.bukkit.block.behavior.SignBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.util.RegistryUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.minecraft.nbt.CompoundTagProxy;
import net.momirealms.craftengine.proxy.minecraft.nbt.ListTagProxy;
import net.momirealms.craftengine.proxy.minecraft.nbt.StringTagProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundBlockEntityDataPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundOpenSignEditorPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.entity.SignTextSlotProxy;

import java.util.List;

public final class SignEditor {
    private static final Object SIGN = RegistryUtils.blockEntityType("minecraft:sign");
    private static final Object HANGING_SIGN = RegistryUtils.blockEntityType("minecraft:hanging_sign");
    private static final String[] EMPTY_LINES = {"", "", "", ""};
    private final BukkitServerPlayer player;
    private final SignBlockEntityController controller;
    private final Object minecraftPos;
    private final boolean front;
    private boolean submitted;

    private SignEditor(BukkitServerPlayer player, SignBlockEntityController controller, boolean front) {
        this.player = player;
        this.controller = controller;
        this.minecraftPos = LocationUtils.toBlockPos(controller.blockEntity().pos);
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
        Object open = VersionHelper.isOrAbove26_3
                ? ClientboundOpenSignEditorPacketProxy.INSTANCE.newInstance(editor.minecraftPos, front ? SignTextSlotProxy.INSTANCE.getFront() : SignTextSlotProxy.INSTANCE.getBack())
                : ClientboundOpenSignEditorPacketProxy.INSTANCE.newInstance(editor.minecraftPos, front);
        player.sendPackets(List.of(editor.textPacket(controller.lines(front)), open), true);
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
                if (SignBlockBehavior.canEdit(this.player, blockEntity)
                        && this.player.canInteractWithBlock(blockEntity.pos, 4.0)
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
            this.player.sendPacket(this.textPacket(EMPTY_LINES), true);
        }
    }

    private Object textPacket(String[] lines) {
        List<Object> messages = ListTagProxy.INSTANCE.newInstance();
        for (String line : lines) {
            messages.add(StringTagProxy.INSTANCE.valueOf(VersionHelper.isOrAbove1_21_5 ? line : GsonHelper.get().toJson(line)));
        }
        Object side = CompoundTagProxy.INSTANCE.newInstance();
        CompoundTagProxy.INSTANCE.put(side, "messages", messages);
        Object tag = CompoundTagProxy.INSTANCE.newInstance();
        CompoundTagProxy.INSTANCE.put(tag, this.front ? "front_text" : "back_text", side);
        return ClientboundBlockEntityDataPacketProxy.INSTANCE.newInstance(this.minecraftPos, this.controller.behavior.hanging() ? HANGING_SIGN : SIGN, tag);
    }
}
