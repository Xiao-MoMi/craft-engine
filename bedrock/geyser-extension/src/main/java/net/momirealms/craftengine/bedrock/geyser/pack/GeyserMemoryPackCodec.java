package net.momirealms.craftengine.bedrock.geyser.pack;

import net.momirealms.craftengine.bedrock.BedrockPackFiles;
import org.geysermc.geyser.api.pack.PackCodec;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.api.pack.ResourcePackManifest;
import org.geysermc.geyser.pack.GeyserResourcePack;
import org.geysermc.geyser.pack.GeyserResourcePackManifest;
import org.geysermc.geyser.util.FileUtils;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.NonWritableChannelException;
import java.nio.channels.SeekableByteChannel;

final class GeyserMemoryPackCodec extends PackCodec {
    private final byte[] data;
    private final byte[] sha256;
    private final ResourcePackManifest manifest;

    GeyserMemoryPackCodec(byte[] data, byte[] manifest) {
        this.data = data;
        this.sha256 = BedrockPackFiles.sha256().digest(data);
        this.manifest = FileUtils.loadJson(new ByteArrayInputStream(manifest), GeyserResourcePackManifest.class);
    }

    @Override
    public byte[] sha256() {
        return this.sha256;
    }

    @Override
    public long size() {
        return this.data.length;
    }

    @Override
    public SeekableByteChannel serialize() {
        return new PackChannel(this.data);
    }

    @Override
    protected ResourcePack create() {
        return this.createBuilder().build();
    }

    @Override
    protected ResourcePack.Builder createBuilder() {
        return new GeyserResourcePack.Builder(this, this.manifest);
    }

    private static final class PackChannel implements SeekableByteChannel {
        private final byte[] data;
        private long position;
        private volatile boolean open = true;

        private PackChannel(byte[] data) {
            this.data = data;
        }

        @Override
        public int read(ByteBuffer destination) throws ClosedChannelException {
            this.ensureOpen();
            if (this.position >= this.data.length) {
                return -1;
            }
            int offset = (int) this.position;
            int length = Math.min(destination.remaining(), this.data.length - offset);
            destination.put(this.data, offset, length);
            this.position += length;
            return length;
        }

        @Override
        public long position() throws ClosedChannelException {
            this.ensureOpen();
            return this.position;
        }

        @Override
        public SeekableByteChannel position(long position) throws ClosedChannelException {
            this.ensureOpen();
            if (position < 0) {
                throw new IllegalArgumentException("Negative position");
            }
            this.position = position;
            return this;
        }

        @Override
        public long size() throws ClosedChannelException {
            this.ensureOpen();
            return this.data.length;
        }

        @Override
        public int write(ByteBuffer source) throws ClosedChannelException {
            this.ensureOpen();
            throw new NonWritableChannelException();
        }

        @Override
        public SeekableByteChannel truncate(long size) throws ClosedChannelException {
            this.ensureOpen();
            throw new NonWritableChannelException();
        }

        @Override
        public boolean isOpen() {
            return this.open;
        }

        @Override
        public void close() {
            this.open = false;
        }

        private void ensureOpen() throws ClosedChannelException {
            if (!this.open) {
                throw new ClosedChannelException();
            }
        }
    }
}
