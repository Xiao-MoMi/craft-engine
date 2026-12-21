package net.momirealms.craftengine.core.pack.bedrock.item.visual;

import com.google.gson.JsonArray;
import net.momirealms.craftengine.core.util.FileUtils;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.JsonContentIndex;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

final class BedrockDisplayCubes implements AutoCloseable {
    private final JsonContentIndex<Part> index = new JsonContentIndex<>(this::readPart);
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

    Part intern(JsonArray layer) throws IOException {
        return this.index.intern(layer, () -> this.writePart(layer));
    }

    private Part writePart(JsonArray layer) throws IOException {
        byte[] bytes = GsonHelper.toString(layer).getBytes(StandardCharsets.UTF_8);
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
        int multiplier = 1;
        for (int i = 0; i < layer.size(); i++) {
            multiplier *= 31;
        }
        return new Part(offset, bytes.length, multiplier, layer.hashCode());
    }

    JsonArray readPart(Part part) throws IOException {
        byte[] bytes = FileUtils.readRegion(this.channel, part.offset(), part.length());
        return GsonHelper.parseJson(new String(bytes, StandardCharsets.UTF_8)).getAsJsonArray();
    }

    JsonArray read(List<Part> parts) throws IOException {
        JsonArray cubes = new JsonArray();
        for (Part part : parts) {
            cubes.addAll(this.readPart(part));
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

    record Part(long offset, int length, int multiplier, int arrayHash) {
        int appendHash(int prefix) {
            // 与把当前部件追加到同一个 JsonArray 后计算的列表哈希相同。
            return (prefix - 1) * this.multiplier + this.arrayHash;
        }
    }
}

