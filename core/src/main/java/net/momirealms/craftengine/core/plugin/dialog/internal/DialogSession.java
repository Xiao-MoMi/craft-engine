package net.momirealms.craftengine.core.plugin.dialog.internal;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.dialog.Dialog;
import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.DialogResponse;
import net.momirealms.craftengine.core.plugin.dialog.action.DialogAction;
import net.momirealms.craftengine.core.plugin.dialog.action.DialogCallback;
import net.momirealms.craftengine.core.plugin.dialog.input.DialogInput;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

@ApiStatus.Internal
public final class DialogSession {
    private static final long LINK_LIFETIME = TimeUnit.MINUTES.toNanos(10);
    private final Player viewer;
    private final LongSupplier clock;
    @Nullable
    private volatile ActiveDialog current;
    @Nullable
    private volatile LinkedHashMap<String, DialogLink> links;

    public DialogSession(Player viewer) {
        this(viewer, System::nanoTime);
    }

    DialogSession(Player viewer, LongSupplier clock) {
        this.viewer = viewer;
        this.clock = clock;
    }

    public boolean show(Dialog dialog) {
        int packetId = this.viewer.plugin().platform().packetIds().clientboundShowDialogPacket$play();
        if (packetId < 0) {
            return false;
        }
        FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer());
        boolean sent = false;
        try {
            // PLAY encodes an inline dialog as holder id zero followed by an unnamed compound.
            packet.writeVarInt(packetId);
            packet.writeVarInt(0);
            packet.writeByte(Tag.TAG_COMPOUND_ID);
            ActiveDialog activeDialog = dialog.hasCallbacks() ? new ActiveDialog() : null;
            DialogPacketWriter writer = new DialogPacketWriter(packet, activeDialog);
            dialog.write(writer);
            writer.end();
            if (!writer.valid()) {
                return false;
            }
            sent = this.submit(packet, activeDialog);
            return sent;
        } catch (IOException e) {
            throw new EncoderException("Failed to encode dialog", e);
        } finally {
            if (!sent) {
                packet.release();
            }
        }
    }

    public boolean show(Key key) {
        int packetId = this.viewer.plugin().platform().packetIds().clientboundShowDialogPacket$play();
        if (packetId < 0) {
            return false;
        }
        int dialogId = this.viewer.plugin().platform().dialogId(key);
        if (dialogId < 0) {
            return false;
        }
        FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer(10));
        boolean sent = false;
        try {
            packet.writeVarInt(packetId);
            packet.writeVarInt(dialogId + 1);
            sent = this.submit(packet, null);
            return sent;
        } finally {
            if (!sent) {
                packet.release();
            }
        }
    }

    private synchronized boolean submit(FriendlyByteBuf packet, @Nullable ActiveDialog activeDialog) {
        if (activeDialog != null) {
            activeDialog.startedAt = this.clock.getAsLong();
        }
        this.viewer.sendPacket(packet);
        this.current = activeDialog;
        return true;
    }

    public synchronized void close(Object clearDialogPacket) {
        this.current = null;
        this.viewer.sendPacket(clearDialogPacket);
    }

    public synchronized ClickEvent<?> bindLink(Dialog dialog) {
        LinkedHashMap<String, DialogLink> links = this.links;
        if (links == null) {
            links = new LinkedHashMap<>();
            this.links = links;
        }
        String path = "dialog/open/" + UUID.randomUUID();
        links.put(path, new DialogLink(dialog, this.clock.getAsLong()));
        return ClickEvent.custom(net.kyori.adventure.key.Key.key(Key.CRAFTENGINE_NAMESPACE, path));
    }

    public synchronized boolean hasAction(Key id) {
        if (!id.isCraftEngineNamespace()) {
            return false;
        }
        ActiveDialog activeDialog = this.current;
        if (activeDialog != null && activeDialog.actions.containsKey(id.value())) {
            return true;
        }
        return this.getLink(id.value()) != null;
    }

    @Nullable
    private DialogLink getLink(String path) {
        Map<String, DialogLink> links = this.links;
        return links == null ? null : links.get(path);
    }

    private void openLink(String path) {
        DialogLink link;
        synchronized (this) {
            link = this.getLink(path);
            if (link == null || link.expired(this.clock.getAsLong())) {
                return;
            }
        }
        this.show(link.dialog);
    }

    public boolean handleClick(Key id, @Nullable Tag payload) {
        if (!id.isCraftEngineNamespace()) {
            return false;
        }
        ActiveDialog activeDialog;
        ActionBinding binding;
        DialogResponse response;
        synchronized (this) {
            activeDialog = this.current;
            binding = activeDialog == null ? null : activeDialog.actions.get(id.value());
            if (binding == null) {
                DialogLink link = this.getLink(id.value());
                if (link == null) {
                    return false;
                }
                if (payload == null && !link.expired(this.clock.getAsLong())) {
                    this.viewer.plugin().scheduler().platform().run(() -> this.openLink(id.value()), null, this.viewer);
                }
                return true;
            }
            long elapsed = this.clock.getAsLong() - activeDialog.startedAt;
            ActionBinding closing = activeDialog.closing;
            if (binding.expired(elapsed) || (closing != null && !closing.expired(elapsed))) {
                return true;
            }
            if (binding == ActionBinding.CLOSE) {
                response = null;
            } else {
                if (binding.remaining == 0 || payload != null && !(payload instanceof CompoundTag)) {
                    return true;
                }
                response = DialogResponse.read(binding.inputs, (CompoundTag) payload);
                if (response == null) {
                    return true;
                }
                // Reserve uses before scheduling so a burst cannot exceed the button's limit.
                if (binding.remaining != ClickCallback.UNLIMITED_USES) {
                    binding.remaining--;
                }
                binding.pending++;
            }
            if (binding.closeOnSubmit) {
                activeDialog.closing = binding;
            }
        }
        this.viewer.plugin().scheduler().platform().run(() -> this.complete(activeDialog, id, binding, response), null, this.viewer);
        return true;
    }

    private void complete(ActiveDialog activeDialog, Key id, ActionBinding binding, @Nullable DialogResponse response) {
        synchronized (this) {
            if (this.current != activeDialog || binding.expired(this.clock.getAsLong() - activeDialog.startedAt)) {
                return;
            }
            if (binding.closeOnSubmit) {
                // Release the previous dialog before a callback can show its replacement.
                this.current = null;
            } else {
                binding.pending--;
                if (binding.pending == 0 && binding.remaining == 0) {
                    activeDialog.actions.remove(id.value());
                    if (--activeDialog.callbacks == 0) {
                        this.current = null;
                    }
                }
            }
        }
        if (binding.callback != null && response != null) {
            binding.callback.accept(response, this.viewer);
        }
    }

    public void expire() {
        if (this.links != null) {
            this.expireLinks();
        }
        ActiveDialog activeDialog = this.current;
        if (activeDialog == null) {
            return;
        }
        long elapsed = this.clock.getAsLong() - activeDialog.startedAt;
        if (elapsed < activeDialog.nextExpiry) {
            return;
        }
        synchronized (this) {
            if (this.current != activeDialog) {
                return;
            }
            activeDialog.removeExpired(elapsed);
            if (activeDialog.callbacks == 0) {
                this.current = null;
            }
        }
    }

    private synchronized void expireLinks() {
        Map<String, DialogLink> links = this.links;
        if (links == null) {
            return;
        }
        long now = this.clock.getAsLong();
        // Equal lifetimes keep expiration in insertion order.
        Iterator<DialogLink> iterator = links.values().iterator();
        while (iterator.hasNext()) {
            if (!iterator.next().expired(now)) {
                return;
            }
            iterator.remove();
        }
        this.links = null;
    }

    public synchronized void clear() {
        this.current = null;
        this.links = null;
    }

    private record DialogLink(Dialog dialog, long createdAt) {
        private boolean expired(long now) {
            return now - this.createdAt >= LINK_LIFETIME;
        }
    }

    static final class ActiveDialog {
        private final Map<String, ActionBinding> actions = new HashMap<>();
        private long startedAt;
        private volatile long nextExpiry = Long.MAX_VALUE;
        private int callbacks;
        @Nullable
        private ActionBinding closing;

        String bind(String prefix, @Nullable DialogAction.CustomClickAction action, DialogBase base) {
            String path = prefix + this.actions.size();
            if (action == null) {
                this.actions.put(path, ActionBinding.CLOSE);
            } else {
                this.actions.put(path, new ActionBinding(action, base));
                this.callbacks++;
                this.nextExpiry = Math.min(this.nextExpiry, action.lifetimeNanos());
            }
            return path;
        }

        private void removeExpired(long elapsed) {
            long next = Long.MAX_VALUE;
            Iterator<ActionBinding> iterator = this.actions.values().iterator();
            while (iterator.hasNext()) {
                ActionBinding binding = iterator.next();
                if (binding == ActionBinding.CLOSE) {
                    continue;
                }
                if (binding.expired(elapsed)) {
                    iterator.remove();
                    this.callbacks--;
                    if (binding == this.closing) {
                        this.closing = null;
                    }
                } else {
                    next = Math.min(next, binding.lifetimeNanos);
                }
            }
            this.nextExpiry = next;
        }
    }

    private static final class ActionBinding {
        private static final ActionBinding CLOSE = new ActionBinding();
        @Nullable
        private final DialogCallback callback;
        private final List<DialogInput<?>> inputs;
        private final long lifetimeNanos;
        private final boolean closeOnSubmit;
        private int remaining;
        private int pending;

        private ActionBinding() {
            this.callback = null;
            this.inputs = List.of();
            this.lifetimeNanos = Long.MAX_VALUE;
            this.closeOnSubmit = true;
        }

        private ActionBinding(DialogAction.CustomClickAction action, DialogBase base) {
            this.callback = action.callback();
            this.inputs = base.inputs();
            this.lifetimeNanos = action.lifetimeNanos();
            this.closeOnSubmit = base.afterAction() != DialogBase.AfterAction.NONE;
            this.remaining = action.uses();
        }

        private boolean expired(long elapsed) {
            return elapsed >= this.lifetimeNanos;
        }
    }
}
