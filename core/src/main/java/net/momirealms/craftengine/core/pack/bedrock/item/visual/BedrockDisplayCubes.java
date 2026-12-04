package net.momirealms.craftengine.core.pack.bedrock.item.visual;

import com.google.gson.JsonArray;
import net.momirealms.craftengine.core.util.FileUtils;
import net.momirealms.craftengine.core.util.GsonHelper;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;

final class BedrockDisplayCubes implements AutoCloseable {
    private final Map<Integer, List<Part>> byHash = new HashMap<>();
    private final byte[] buffer = new byte[8192];
    private final Path file;
    private final SeekableByteChannel channel;

    BedrockDisplayCubes(Path root) throws IOException {
        this.file = Files.createTempFile(Files.createDirectories(root), ".display-cubes-", ".tmp");
        try {
            this.channel = Files.newByteChannel(this.file, StandardOpenOption.READ, StandardOpenOption.WRITE);
        } catch (IOException e) {
            Files.deleteIfExists(this.file);
            throw e;
        }
    }

    List<Part> store(List<JsonArray> layers) throws IOException {
        List<Part> result = new ArrayList<>(layers.size());
        for (JsonArray layer : layers) {
            if (!layer.isEmpty()) {
                result.add(this.intern(layer));
            }
        }
        return result;
    }

    private Part intern(JsonArray layer) throws IOException {
        byte[] bytes = GsonHelper.toString(layer).getBytes(StandardCharsets.UTF_8);
        List<Part> matches = this.byHash.computeIfAbsent(Arrays.hashCode(bytes), ignored -> new ArrayList<>(1));
        for (Part part : matches) {
            if (part.length() == bytes.length && FileUtils.regionEquals(this.channel, part.offset(), bytes, this.buffer)) {
                return part;
            }
        }
        long offset = this.channel.size();
        this.channel.position(offset);
        ByteBuffer data = ByteBuffer.wrap(bytes);
        try {
            while (data.hasRemaining()) {
                this.channel.write(data);
            }
        } catch (IOException e) {
            this.channel.truncate(offset);
            throw e;
        }
        Part part = new Part(offset, bytes.length);
        matches.add(part);
        return part;
    }

    JsonArray read(List<Part> parts) throws IOException {
        JsonArray cubes = new JsonArray();
        for (Part part : parts) {
            byte[] bytes = new byte[part.length()];
            this.channel.position(part.offset());
            ByteBuffer data = ByteBuffer.wrap(bytes);
            while (data.hasRemaining()) {
                if (this.channel.read(data) < 0) {
                    throw new EOFException("Incomplete display geometry");
                }
            }
            cubes.addAll(GsonHelper.parseJson(new String(bytes, StandardCharsets.UTF_8)).getAsJsonArray());
        }
        return cubes;
    }

    @Override
    public void close() throws IOException {
        try {
            this.channel.close();
        } finally {
            Files.deleteIfExists(this.file);
        }
    }

    record Part(long offset, int length) {
    }
}

