package net.momirealms.craftengine.bedrock.geyser.network;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.channel.PendingWriteQueue;
import io.netty.util.ReferenceCountUtil;
import io.netty.util.concurrent.EventExecutor;
import io.netty.util.concurrent.PromiseNotifier;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.jetbrains.annotations.Nullable;

import java.nio.channels.ClosedChannelException;
import java.util.ArrayDeque;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

public final class GeyserPacketHandler extends ChannelDuplexHandler {
    private final GeyserPlayer player;
    private final GeyserBedrockPackets packets;
    private final EventExecutor sessionLoop;
    private final ArrayDeque<GeyserPacketBatch> pending = new ArrayDeque<>();
    private PendingWriteQueue writes;
    private Consumer<BedrockPacket> writer;
    private Runnable endOfTurn;
    private GeyserPacketBatch current;
    private boolean scheduled;
    private boolean stopped;
    private ChannelPromise packReady;

    public GeyserPacketHandler(GeyserPlayer player, GeyserBedrockPackets packets) {
        this.player = player;
        this.packets = packets;
        this.sessionLoop = player.session().getTickEventLoop();
    }

    @Override
    public void handlerAdded(ChannelHandlerContext context) {
        this.writes = new PendingWriteQueue(context);
        this.writer = this.deferredWriter(context);
        this.endOfTurn = () -> {
            this.scheduled = false;
            this.submit(context);
        };
    }

    @Override
    public void channelRead(ChannelHandlerContext context, Object message) {
        this.submit(context);
        if (this.packReady != null) {
            this.packReady.addListener(done -> {
                if (done.isSuccess() && !this.stopped) {
                    this.channelRead(context, message);
                } else {
                    ReferenceCountUtil.release(message);
                }
            });
        } else if (message instanceof BedrockPacketWrapper wrapper && wrapper.getPacket() instanceof ResourcePackClientResponsePacket response
                && (response.getStatus() == ResourcePackClientResponsePacket.Status.COMPLETED || response.getStatus() == ResourcePackClientResponsePacket.Status.REFUSED)) {
            this.confirmPack(context, wrapper, response.getStatus());
        } else {
            context.fireChannelRead(message);
        }
    }

    private void confirmPack(ChannelHandlerContext context, BedrockPacketWrapper wrapper, ResourcePackClientResponsePacket.Status status) {
        // Geyser 在收到 COMPLETED 后直接开始认证，须等会话线程先确定资源包状态。
        ChannelPromise ready = context.newPromise();
        this.packReady = ready;
        ready.addListener(done -> {
            this.packReady = null;
            if (done.isSuccess() && !this.stopped) {
                context.fireChannelRead(wrapper);
            } else {
                wrapper.release();
                if (!this.stopped) {
                    context.fireExceptionCaught(done.cause());
                }
            }
        });
        try {
            PromiseNotifier.cascade(false, this.sessionLoop.submit(() -> this.player.confirmClientPack(status), null), ready);
        } catch (RejectedExecutionException error) {
            ready.tryFailure(error);
        }
    }

    @Override
    public void channelReadComplete(ChannelHandlerContext context) {
        if (this.packReady == null) {
            context.fireChannelReadComplete();
        } else {
            this.packReady.addListener(done -> {
                if (done.isSuccess() && !this.stopped) {
                    this.channelReadComplete(context);
                }
            });
        }
    }

    @Override
    public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) {
        if (this.stopped) {
            ReferenceCountUtil.release(message);
            promise.tryFailure(new ClosedChannelException());
            return;
        }
        this.write(context, message, promise, this.packets.event(message, this.writer));
    }

    private boolean idle() {
        return this.current == null && this.pending.isEmpty();
    }

    private GeyserPacketBatch batch() {
        if (this.current == null) {
            this.current = new GeyserPacketBatch();
        }
        return this.current;
    }

    private void write(ChannelHandlerContext context, Object message, ChannelPromise promise, @Nullable GeyserPacketEvent<?> event) {
        if (event == null && this.idle()) {
            context.write(message, promise);
            return;
        }
        // 等待期间仍由 Netty 维护原始 promise 和待写字节水位。
        boolean full = this.batch().add(event);
        this.writes.add(message, promise);
        if (full) {
            this.submit(context);
        } else if (!this.scheduled) {
            this.scheduled = true;
            context.executor().execute(this.endOfTurn);
        }
    }

    public Consumer<BedrockPacket> deferredWriter(ChannelHandlerContext context) {
        return packet -> {
            try {
                context.executor().execute(() -> this.writeDeferred(context, packet));
            } catch (RejectedExecutionException error) {
                ReferenceCountUtil.release(packet);
                throw error;
            }
        };
    }

    private void writeDeferred(ChannelHandlerContext context, BedrockPacket packet) {
        if (this.stopped) {
            ReferenceCountUtil.release(packet);
            return;
        }
        BedrockPacketWrapper wrapper = BedrockPacketWrapper.create(0, 0, 0, packet, null);
        this.write(context, wrapper, context.voidPromise(), null);
        this.flush(context);
    }

    @Override
    public void flush(ChannelHandlerContext context) {
        if (this.idle()) {
            context.flush();
            return;
        }
        this.batch().flush = true;
        this.submit(context);
    }

    private void submit(ChannelHandlerContext context) {
        GeyserPacketBatch batch = this.current;
        if (batch == null) {
            return;
        }
        this.current = null;
        this.pending.addLast(batch);
        if (!batch.needsSession()) {
            this.complete(context, batch);
            return;
        }
        try {
            this.sessionLoop.execute(() -> {
                batch.process(this.player);
                try {
                    context.executor().execute(() -> this.complete(context, batch));
                } catch (RejectedExecutionException error) {
                    batch.discard();
                }
            });
        } catch (RejectedExecutionException error) {
            batch.reject(error);
            this.complete(context, batch);
        }
    }

    private void complete(ChannelHandlerContext context, GeyserPacketBatch batch) {
        batch.ready = true;
        // 直通批次可能先就绪。写完再移除队首，避免 promise 回调里的新包插队。
        if (this.pending.peekFirst() != batch) {
            return;
        }
        while ((batch = this.pending.peekFirst()) != null && batch.ready) {
            batch.write(context, this.writes);
            if (batch.flush && !this.stopped) {
                context.flush();
            }
            if (batch.after != null) {
                batch.after.run();
            }
            this.pending.removeFirst();
        }
    }

    @Override
    public void close(ChannelHandlerContext context, ChannelPromise promise) {
        this.afterPending(context, () -> context.close(promise));
    }

    @Override
    public void disconnect(ChannelHandlerContext context, ChannelPromise promise) {
        this.afterPending(context, () -> context.disconnect(promise));
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext context, Object event) {
        this.submit(context);
        context.fireUserEventTriggered(event);
    }

    private void afterPending(ChannelHandlerContext context, Runnable action) {
        if (this.idle() || this.stopped) {
            action.run();
            return;
        }
        this.batch().after = action;
        this.submit(context);
    }

    @Override
    public void channelInactive(ChannelHandlerContext context) {
        this.stop();
        context.fireChannelInactive();
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext context) {
        this.stop();
    }

    private void stop() {
        if (this.stopped) {
            return;
        }
        this.stopped = true;
        ClosedChannelException cause = new ClosedChannelException();
        if (this.packReady != null) {
            this.packReady.tryFailure(cause);
        }
        if (this.current != null) {
            this.current.reject(cause);
            this.current = null;
        }
        this.writes.removeAndFailAll(cause);
    }
}
