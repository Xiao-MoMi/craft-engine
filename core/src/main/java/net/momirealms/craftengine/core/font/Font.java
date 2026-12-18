package net.momirealms.craftengine.core.font;

import com.google.common.collect.Sets;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.util.Key;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Font {
    private final Key key;
    private final Map<Integer, Float> spaces = new LinkedHashMap<>();
    private final Map<Integer, BitmapImage> idToCodepoint = new LinkedHashMap<>();

    public Font(Key key) {
        this.key = key;
    }

    public boolean isCodepointInUse(int codepoint) {
        if (codepoint == 0) {
            return false;
        }
        return this.idToCodepoint.containsKey(codepoint) || this.spaces.containsKey(codepoint);
    }

    public Collection<Integer> codepointsInUse() {
        return Sets.union(this.idToCodepoint.keySet(), this.spaces.keySet());
    }

    void addSpace(int codepoint, float advance) {
        this.spaces.put(codepoint, advance);
    }

    public boolean hasSpaces() {
        return !this.spaces.isEmpty();
    }

    public JsonObject spaceProvider() {
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "space");
        JsonObject advances = new JsonObject();
        this.spaces.forEach((codepoint, width) -> advances.addProperty(Character.toString(codepoint), width));
        provider.add("advances", advances);
        return provider;
    }

    public BitmapImage bitmapImageByCodepoint(int codepoint) {
        return this.idToCodepoint.get(codepoint);
    }

    public synchronized void addBitmapImage(int codepoint, BitmapImage image) {
        this.idToCodepoint.put(codepoint, image);
    }

    public Key key() {
        return key;
    }

    public Collection<BitmapImage> bitmapImages() {
        return this.idToCodepoint.values().stream().distinct().toList();
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) return true;
        if (object == null || getClass() != object.getClass()) return false;
        Font font = (Font) object;
        return this.key.equals(font.key);
    }

    @Override
    public int hashCode() {
        return this.key.hashCode();
    }
}
