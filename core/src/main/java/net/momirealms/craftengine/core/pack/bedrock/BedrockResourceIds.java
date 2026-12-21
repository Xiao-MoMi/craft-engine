package net.momirealms.craftengine.core.pack.bedrock;

import net.momirealms.craftengine.core.util.Key;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

public final class BedrockResourceIds {
    private final LinkedHashMap<Key, Key> items = new LinkedHashMap<>();
    private final Map<String, Key> definitions = new HashMap<>();

    public void claimItem(Key identifier, Key source) throws IOException {
        Key previous = this.items.putIfAbsent(identifier, source);
        if (previous != null) {
            throw new IOException("Conflicting Bedrock item ID " + identifier + " from " + previous + " and " + source);
        }
    }

    public void claimAlias(Key alias, Key item) throws IOException {
        this.claimItem(alias, this.items.getOrDefault(item, item));
    }

    public boolean belongsTo(Key identifier, Key source) {
        return source.equals(this.items.get(identifier));
    }

    public void discardVariant(Key identifier) {
        this.items.remove(identifier);
    }

    public void discardItem(Key source, Consumer<Key> discard) {
        // 单个物品的变体和世界视图连续写入，跳过时只回退当前物品的登记。
        while (!this.items.isEmpty() && source.equals(this.items.lastEntry().getValue())) {
            discard.accept(this.items.pollLastEntry().getKey());
        }
    }

    public void claimDefinition(String identifier, Key source) throws IOException {
        Key previous = this.definitions.putIfAbsent(identifier, source);
        if (previous != null && !previous.equals(source)) {
            throw new IOException("Conflicting Bedrock resource ID " + identifier + " from " + this.describe(previous) + " and " + this.describe(source));
        }
    }

    private String describe(Key source) {
        Key item = this.items.get(source);
        return item == null ? source.asString() : item + " (" + source + ")";
    }
}
