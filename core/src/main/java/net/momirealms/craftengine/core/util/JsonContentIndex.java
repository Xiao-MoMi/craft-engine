package net.momirealms.craftengine.core.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class JsonContentIndex<T> {
    private static final int OBJECT = 0;
    private static final int ARRAY = 1;
    private static final int END = 2;
    private static final int NULL = 3;
    private static final int TRUE = 4;
    private static final int FALSE = 5;
    private static final int INLINE_STRING = 6;
    private static final int INLINE_NUMBER = 7;
    private static final int FIRST_SYMBOL = 8;
    private static final int MAX_SYMBOLS = 8192;
    private static final int MAX_SYMBOL_LENGTH = 256;

    private final Reader<T> reader;
    private final int maxCachedTokens;
    private final Map<Integer, List<T>> byHash = new HashMap<>();
    private final LinkedHashMap<T, int[]> recent = new LinkedHashMap<>(16, 0.75f, true);
    private final Object2IntOpenHashMap<String> symbols = new Object2IntOpenHashMap<>();
    private final Object2IntOpenHashMap<Number> numbers = new Object2IntOpenHashMap<>();
    private final IntArrayList key = new IntArrayList();
    private final IntArrayList stored = new IntArrayList();
    private int cachedTokens;

    public JsonContentIndex(Reader<T> reader) {
        this(reader, 8 * 1024 * 1024 / Integer.BYTES);
    }

    JsonContentIndex(Reader<T> reader, int maxCachedTokens) {
        this.reader = reader;
        this.maxCachedTokens = maxCachedTokens;
    }

    public T intern(JsonElement value, Writer<T> writer) throws IOException {
        this.key.clear();
        this.collect(value, this.key);
        int hash = this.key.hashCode();
        List<T> candidates = this.byHash.get(hash);
        if (candidates != null) {
            for (T candidate : candidates) {
                int[] cached = this.recent.get(candidate);
                if (cached != null) {
                    if (Arrays.equals(this.key.elements(), 0, this.key.size(), cached, 0, cached.length)) {
                        return candidate;
                    }
                } else {
                    // 冷候选只读回该定义的字节区间。冷热路径逐项核对同一套标记，哈希仅用于选择候选。
                    this.stored.clear();
                    this.collect(this.reader.read(candidate), this.stored);
                    if (this.key.equals(this.stored)) {
                        this.cache(candidate);
                        return candidate;
                    }
                }
            }
        }
        T result = writer.write();
        this.byHash.computeIfAbsent(hash, ignored -> new ArrayList<>(1)).add(result);
        this.cache(result);
        return result;
    }

    private void cache(T value) {
        int size = this.key.size();
        if (size > this.maxCachedTokens) {
            return;
        }
        while (this.cachedTokens + size > this.maxCachedTokens) {
            this.cachedTokens -= this.recent.pollFirstEntry().getValue().length;
        }
        this.recent.put(value, this.key.toIntArray());
        this.cachedTokens += size;
    }

    private void collect(JsonElement value, IntArrayList output) {
        if (value instanceof JsonObject object) {
            output.add(OBJECT);
            for (Map.Entry<String, JsonElement> field : object.entrySet()) {
                // GsonHelper.toString 使用 Gson 默认的空值策略，忽略对象里的 null，保留数组里的 null。
                if (!field.getValue().isJsonNull()) {
                    this.literal(field.getKey(), false, output);
                    this.collect(field.getValue(), output);
                }
            }
            output.add(END);
        } else if (value instanceof JsonArray array) {
            output.add(ARRAY);
            for (int i = 0; i < array.size(); i++) {
                this.collect(array.get(i), output);
            }
            output.add(END);
        } else if (value instanceof JsonPrimitive primitive) {
            if (primitive.isString()) {
                this.literal(primitive.getAsString(), false, output);
            } else if (primitive.isNumber()) {
                this.number(primitive.getAsNumber(), output);
            } else {
                output.add(primitive.getAsBoolean() ? TRUE : FALSE);
            }
        } else {
            output.add(NULL);
        }
    }

    private void number(Number number, IntArrayList output) {
        boolean cacheable = number instanceof Float || number instanceof Double || number instanceof Integer
                || number instanceof Long || number instanceof Short || number instanceof Byte;
        int token = cacheable ? this.numbers.getInt(number) : 0;
        if (token != 0) {
            output.add(token);
        } else {
            // 数字的实际输出文本参与比较，保留 1、1.0、-0.0 和解析自 JSON 的精度。
            token = this.literal(number.toString(), true, output);
            if (cacheable && token != 0 && this.numbers.size() < MAX_SYMBOLS) {
                this.numbers.put(number, token);
            }
        }
    }

    private int literal(String text, boolean number, IntArrayList output) {
        int symbol = this.symbols.getInt(text);
        if (symbol == 0 && this.symbols.size() < MAX_SYMBOLS && text.length() <= MAX_SYMBOL_LENGTH) {
            // 同一文本的字符串和数字各占一个编号。字典只增不换号，已保存的键始终有效。
            symbol = FIRST_SYMBOL + this.symbols.size() * 2;
            this.symbols.put(text, symbol);
        }
        if (symbol != 0) {
            int token = number ? symbol + 1 : symbol;
            output.add(token);
            return token;
        }
        output.add(number ? INLINE_NUMBER : INLINE_STRING);
        output.add(text.length());
        for (int i = 0; i < text.length(); i++) {
            output.add(text.charAt(i));
        }
        return 0;
    }

    @FunctionalInterface
    public interface Reader<T> {
        JsonElement read(T stored) throws IOException;
    }

    @FunctionalInterface
    public interface Writer<T> {
        T write() throws IOException;
    }
}
