package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.FaceDef;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Texture;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DTextures.Frame;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.util.BitSet;

import static net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModelJson.vector;
import static net.momirealms.craftengine.core.util.GsonHelper.getAsInt;

final class BedrockArmorAtlas {
    private final BufferedImage image;
    private final Placement[] placements;

    private BedrockArmorAtlas(BufferedImage image, Placement[] placements) {
        this.image = image;
        this.placements = placements;
    }

    @Nullable
    static BedrockArmorAtlas create(Equipment3DModel model) throws IOException {
        int size = model.textures().size();
        BitSet used = new BitSet(size);
        for (Equipment3DModel.Cube cube : model.cubes()) {
            for (FaceDef face : cube.faces().values()) {
                used.set(face.texture());
            }
        }
        Frame[] frames = new Frame[size];
        Placement[] placements = new Placement[size];
        int width = 0;
        int height = 0;
        for (int i = used.nextSetBit(0); i >= 0; i = used.nextSetBit(i + 1)) {
            Texture texture = model.textures().get(i);
            if (texture.source() == null || texture.source().isBlank() || !Equipment3DTextures.isBase(texture.name())) {
                continue;
            }
            if (texture.uvWidth() <= 0 || texture.uvHeight() <= 0) {
                throw new IOException("Invalid UV dimensions for equipment texture " + texture.name());
            }
            Frame frame = firstFrame(Equipment3DImage.decode(texture.source()), texture);
            frames[i] = frame;
            placements[i] = new Placement(height, (double) frame.width() / texture.uvWidth(), (double) frame.height() / texture.uvHeight());
            width = Math.max(width, frame.width());
            height = Math.addExact(height, frame.height());
        }
        if (width == 0) {
            return null;
        }

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < frames.length; i++) {
            Frame frame = frames[i];
            if (frame == null) {
                continue;
            }
            int offset = placements[i].top() * width;
            if (frame.width() == width) {
                frame.copyTo(pixels, offset);
            } else {
                for (int y = 0; y < frame.height(); y++) {
                    System.arraycopy(frame.source().pixels(), frame.offset() + y * frame.source().width(), pixels, offset + y * width, frame.width());
                }
            }
        }
        return new BedrockArmorAtlas(image, placements);
    }

    static Frame firstFrame(Equipment3DImage image, Texture texture) throws IOException {
        if (texture.mcmeta() == null || !(texture.mcmeta().get("animation") instanceof JsonObject animation)) {
            return new Frame(image);
        }
        int size = Math.min(image.width(), image.height());
        int width = getAsInt(animation.get("width"), animation.has("height") ? image.width() : size);
        int height = getAsInt(animation.get("height"), animation.has("width") ? image.height() : size);
        if (width <= 0 || height <= 0 || image.width() % width != 0 || image.height() % height != 0) {
            throw new IOException("Invalid frame dimensions for equipment texture " + texture.name());
        }
        int columns = image.width() / width;
        int count = columns * (image.height() / height);
        // A static snapshot follows the playback order, including a single explicitly selected frame.
        if (animation.get("frames") instanceof JsonArray frames) {
            int defaultTime = getAsInt(animation.get("frametime"), 1);
            for (JsonElement entry : frames) {
                int time = defaultTime;
                if (entry instanceof JsonObject timed) {
                    time = getAsInt(timed.get("time"), defaultTime);
                    entry = timed.get("index");
                }
                if (time <= 0 || !(entry instanceof JsonPrimitive number) || !number.isNumber()) {
                    continue;
                }
                int index = number.getAsInt();
                if (index >= 0 && index < count && index == number.getAsDouble()) {
                    int offset = index / columns * height * image.width() + index % columns * width;
                    return new Frame(image, offset, width, height);
                }
            }
        }
        return new Frame(image, 0, width, height);
    }

    int width() {
        return this.image.getWidth();
    }

    int height() {
        return this.image.getHeight();
    }

    BufferedImage image() {
        return this.image;
    }

    @Nullable
    JsonObject face(String direction, FaceDef face) {
        Placement placement = this.placements[face.texture()];
        if (placement == null) {
            return null;
        }
        double[] uv = face.uv();
        int start = direction.equals("up") || direction.equals("down") ? 2 : 0;
        int end = 2 - start;
        JsonObject result = new JsonObject();
        result.add("uv", vector(uv[start] * placement.scaleX(), uv[start + 1] * placement.scaleY() + placement.top()));
        result.add("uv_size", vector((uv[end] - uv[start]) * placement.scaleX(), (uv[end + 1] - uv[start + 1]) * placement.scaleY()));
        int quarterTurns = (Math.floorMod(face.rotation(), 360) + 89) / 90;
        int rotation = (quarterTurns & 3) * 90;
        if (rotation != 0) {
            result.addProperty("uv_rotation", rotation);
        }
        return result;
    }

    private record Placement(int top, double scaleX, double scaleY) {
    }
}
