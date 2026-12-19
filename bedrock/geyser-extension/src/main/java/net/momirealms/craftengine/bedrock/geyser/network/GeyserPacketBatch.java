package net.momirealms.craftengine.bedrock.geyser.network;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.PendingWriteQueue;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import org.jetbrains.annotations.Nullable;

final class GeyserPacketBatch {
    private static final int LIMIT = 256;
    private GeyserPacketEvent<?> first;
    private GeyserPacketEvent<?> last;
    private int size;
    boolean ready;
    boolean flush;
    Runnable after;

    boolean add(@Nullable GeyserPacketEvent<?> event) {
        // 原包都在 PendingWriteQueue 中。这里只串联需要会话处理的事件，记录它们在本批中的位置。
        if (event != null) {
            event.index = this.size;
            if (this.last == null) {
                this.first = event;
            } else {
                this.last.next = event;
            }
            this.last = event;
        }
        this.size++;
        return this.size == LIMIT;
    }

    boolean needsSession() {
        return this.first != null;
    }

    void process(GeyserPlayer player) {
        for (GeyserPacketEvent<?> event = this.first; event != null; event = event.next) {
            event.process(player);
        }
    }

    void reject(Throwable cause) {
        for (GeyserPacketEvent<?> event = this.first; event != null; event = event.next) {
            event.reject(cause);
        }
    }

    void write(ChannelHandlerContext context, PendingWriteQueue writes) {
        GeyserPacketEvent<?> event = this.first;
        for (int index = 0; index < this.size; index++) {
            if (event != null && event.index == index) {
                event.write(context, writes);
                event = event.next;
            } else {
                writes.removeAndWrite();
            }
        }
    }

    void discard() {
        for (GeyserPacketEvent<?> event = this.first; event != null; event = event.next) {
            event.discard();
        }
    }
}
