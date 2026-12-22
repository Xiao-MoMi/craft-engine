package net.momirealms.craftengine.bedrock.geyser.network;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.PendingWriteQueue;
import io.netty.util.ReferenceCountUtil;
import net.momirealms.craftengine.bedrock.geyser.entity.display.model.ModelDisplayProperties;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.packet.AddEntityPacket;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.RemoveEntityPacket;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class GeyserPacketEvent<T extends BedrockPacket> {
    private final BedrockPacketWrapper wrapper;
    private final BiConsumer<GeyserPlayer, GeyserPacketEvent<T>> dispatch;
    private final Consumer<BedrockPacket> writer;
    private T packet;
    private List<BedrockPacketWrapper> before;
    private boolean cancelled;
    private boolean modified;
    private Throwable failure;
    int index;
    GeyserPacketEvent<?> next;

    GeyserPacketEvent(BedrockPacketWrapper wrapper, Class<T> type, BiConsumer<GeyserPlayer, GeyserPacketEvent<T>> dispatch, Consumer<BedrockPacket> writer) {
        this.wrapper = wrapper;
        this.packet = type.cast(wrapper.getPacket());
        this.dispatch = dispatch;
        this.writer = writer;
        // 通道关闭时 Netty 可以先清空写队列，会话线程仍持有正在处理的包。
        wrapper.retain();
    }

    void process(GeyserPlayer player) {
        try {
            if (!player.isClosed()) {
                this.dispatch.accept(player, this);
            } else {
                this.modified = true;
            }
        } catch (Throwable error) {
            this.failure = error;
        } finally {
            this.wrapper.release();
        }
    }

    void reject(Throwable cause) {
        this.failure = cause;
        this.wrapper.release();
    }

    void write(ChannelHandlerContext context, PendingWriteQueue writes) {
        if (this.before != null) {
            for (BedrockPacketWrapper extra : this.before) {
                if (writes.isEmpty()) {
                    extra.release();
                } else {
                    context.write(extra);
                }
            }
        }
        // 前一个 promise 的回调可能已经移除了处理器并清空队列。
        if (writes.isEmpty()) {
            return;
        }
        if (this.packet instanceof AddEntityPacket spawn && writes.size() >= 3) {
            this.skipEmptyDisplay(spawn);
        }
        if (this.failure != null) {
            writes.remove().tryFailure(this.failure);
        } else if (this.cancelled) {
            writes.remove().trySuccess();
        } else {
            writes.removeAndWrite();
        }
    }

    private void skipEmptyDisplay(AddEntityPacket spawn) {
        GeyserPacketEvent<?> remove = this.next;
        if (remove == null || !(remove.packet instanceof RemoveEntityPacket removal)) {
            return;
        }
        GeyserPacketEvent<?> target = remove.next;
        // 事件链不含直通包。校验原序号和子客户端，所有事件已正常处理，最终生成包原样写出。
        if (target != null && target.packet instanceof AddEntityPacket replacement
                && this.unchanged() && remove.unchanged() && target.unchanged()
                && remove.follows(this) && target.follows(remove)
                && ModelDisplayProperties.replacesEmptyDisplay(spawn, removal, replacement)) {
            this.cancelled = true;
            remove.cancelled = true;
        }
    }

    private boolean unchanged() {
        return !this.cancelled && !this.modified && this.before == null && this.failure == null;
    }

    private boolean follows(GeyserPacketEvent<?> previous) {
        return this.index == previous.index + 1
                && this.wrapper.getSenderSubClientId() == previous.wrapper.getSenderSubClientId()
                && this.wrapper.getTargetSubClientId() == previous.wrapper.getTargetSubClientId();
    }

    void discard() {
        if (this.before != null) {
            for (BedrockPacketWrapper extra : this.before) {
                extra.release();
            }
        }
    }

    public T packet() {
        return this.packet;
    }

    public void setPacket(T packet) {
        BedrockPacket previous = this.wrapper.getPacket();
        if (previous == packet) {
            return;
        }
        // 替换后原包的编码缓存和包头已失效。
        this.packet = packet;
        this.modified = true;
        this.wrapper.setPacket(packet);
        ReferenceCountUtil.release(previous);
        ReferenceCountUtil.release(this.wrapper.getPacketBuffer());
        this.wrapper.setPacketBuffer(null);
        this.wrapper.setHeaderLength((byte) 0);
    }

    public void writeBefore(BedrockPacket packet) {
        if (this.before == null) {
            this.before = new ArrayList<>(2);
        }
        this.before.add(BedrockPacketWrapper.create(0, 0, 0, packet, null));
    }

    public Consumer<BedrockPacket> deferredWriter() {
        this.modified = true;
        return this.writer;
    }

    public boolean isCancelled() {
        return this.cancelled;
    }

    public void setCancelled(boolean cancelled) {
        this.modified |= this.cancelled != cancelled;
        this.cancelled = cancelled;
    }
}
