package net.momirealms.craftengine.core.pack.bedrock.sound;

import net.momirealms.craftengine.core.pack.bedrock.BedrockInputException;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.input.BoundedInputStream;
import org.apache.commons.io.input.ProxyInputStream;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

final class PreparedAudio implements Closeable {
    private int remainingBytes = 1024 * 1024;
    private SeekableByteChannel file;
    private OutputStream output;
    private byte[] buffer;
    private long end;

    SoundResource prepare(SoundResource resource, boolean cacheSmall) throws IOException {
        if (!(resource instanceof SoundResource.Archived archive)) {
            return resource;
        }
        try (InputStream input = this.openSample(archive)) {
            long size = archive.entry().getSize();
            if (cacheSmall && size >= 0 && size < this.remainingBytes) {
                // 额外读取一个字节，确保 ZIP 声明的长度偏小时也能读完并校验整个样本。
                byte[] bytes = new byte[(int) size + 1];
                int length = input.readNBytes(bytes, 0, bytes.length);
                if (length < bytes.length) {
                    this.remainingBytes -= bytes.length;
                    return () -> new ByteArrayInputStream(bytes, 0, length);
                }
                return this.stage(input, bytes);
            }
            return this.stage(input, null);
        }
    }

    private InputStream openSample(SoundResource.Archived archive) throws BedrockInputException {
        try {
            // copyLarge 同时读 ZIP 和写暂存文件，只把输入端的错误标记为样本不可用。
            return new ProxyInputStream(archive.open()) {
                @Override
                protected void handleIOException(IOException exception) throws BedrockInputException {
                    throw new BedrockInputException(exception);
                }
            };
        } catch (IOException exception) {
            throw new BedrockInputException(exception);
        }
    }

    private SoundResource stage(InputStream input, @Nullable byte[] prefix) throws IOException {
        if (this.file == null) {
            Path path = Files.createTempFile("craftengine-sounds-", ".tmp");
            try {
                this.file = Files.newByteChannel(path, StandardOpenOption.READ, StandardOpenOption.WRITE, StandardOpenOption.DELETE_ON_CLOSE);
            } catch (IOException failure) {
                Files.deleteIfExists(path);
                throw failure;
            }
            this.output = Channels.newOutputStream(this.file);
            this.buffer = new byte[16384];
        }
        // 声音解析和写出串行进行，所有暂存样本共用一个文件，读取后从上次写完的位置继续追加。
        long offset = this.end;
        this.file.position(offset);
        if (prefix != null) {
            this.output.write(prefix);
        }
        long length = IOUtils.copyLarge(input, this.output, this.buffer) + (prefix == null ? 0 : prefix.length);
        this.end += length;
        return () -> {
            this.file.position(offset);
            return BoundedInputStream.builder().setInputStream(Channels.newInputStream(this.file)).setMaxCount(length).setPropagateClose(false).get();
        };
    }

    @Override
    public void close() throws IOException {
        if (this.file != null) {
            this.file.close();
        }
    }
}
