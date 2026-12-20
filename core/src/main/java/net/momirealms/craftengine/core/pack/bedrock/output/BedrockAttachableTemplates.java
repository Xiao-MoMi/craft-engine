package net.momirealms.craftengine.core.pack.bedrock.output;

import com.google.gson.*;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.core.pack.bedrock.BedrockFormatVersions;
import net.momirealms.craftengine.core.pack.bedrock.item.render.BedrockItemUseScripts;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

final class BedrockAttachableTemplates {
    private static final String DIRECTORY = "attachables/";
    private static final String SUFFIX = ".attachable.json";
    private final NavigableMap<String, Binding> owners = new TreeMap<>();
    private final Map<String, HeldHead> heldHeads = new HashMap<>();
    private int nextOwner;
    private final List<Object> parts = new ArrayList<>();
    private final Object2IntOpenHashMap<Object> partIds = new Object2IntOpenHashMap<>();
    private final Set<String> textures = new HashSet<>();
    private final Set<String> geometries = new HashSet<>();
    private Map<String, String> textureAliases = Map.of();
    private Map<String, String> geometryAliases = Map.of();
    private final BedrockItemUseScripts useScripts;
    private String protectedDirectory;
    private UnaryOperator<String> clientValues;
    private Map<String, String> clientKeys = Map.of();

    BedrockAttachableTemplates(BedrockItemUseScripts useScripts) {
        this.useScripts = useScripts;
        this.partIds.defaultReturnValue(-1);
    }

    private static String path(Key id) {
        return DIRECTORY + id.namespace() + '/' + id.value() + SUFFIX;
    }

    void put(Key id, JsonObject description) {
        int template = this.object(description, true);
        String path = path(id);
        Binding previous = this.owners.get(path);
        int number = previous == null ? this.nextOwner++ : previous.number();
        this.owners.put(path, new Binding(number, template));
    }

    void bindHeldHead(Key id, Key model, String material, boolean viewer) {
        int template = this.owners.get(path(id)).template();
        this.heldHeads.put(id.asString(), new HeldHead(model, material, template));
        if (viewer) {
            // 主 ID 给本人使用，头槽及扩展生成的其他手持外观沿用原始静态模板。
            JsonObject description = this.expand(template).getAsJsonObject();
            description.getAsJsonObject("textures").addProperty(material, BedrockPackLayout.VIEWER_HEAD_TEXTURE);
            this.put(id, description);
        }
    }

    boolean hasHeldHeads() {
        return !this.heldHeads.isEmpty();
    }

    @Nullable
    HeldHead heldHead(String id) {
        return this.heldHeads.get(id);
    }

    private int object(JsonObject object, boolean description) {
        int size = object.size() - (description && object.has("identifier") ? 1 : 0);
        int[] children = new int[size * 2];
        int index = 0;
        for (Map.Entry<String, JsonElement> field : object.entrySet()) {
            String name = field.getKey();
            if (description && name.equals("identifier")) {
                continue;
            }
            children[index++] = this.intern(name);
            children[index++] = this.part(field.getValue());
            if (description && (name.equals("textures") || name.equals("geometry"))) {
                BedrockResourceSharing.collectStrings(field.getValue(), name.equals("textures") ? this.textures : this.geometries);
            }
        }
        return this.intern(new Sequence(true, children));
    }

    private int part(JsonElement element) {
        if (element instanceof JsonObject object) {
            return this.object(object, false);
        }
        if (element instanceof JsonArray array) {
            int[] children = new int[array.size()];
            for (int i = 0; i < children.length; i++) {
                children[i] = this.part(array.get(i));
            }
            return this.intern(new Sequence(false, children));
        }
        if (element instanceof JsonPrimitive primitive && primitive.isString()) {
            return this.intern(primitive.getAsString());
        }
        return this.intern(new Literal(element.toString()));
    }

    private int intern(Object part) {
        int next = this.parts.size();
        int existing = this.partIds.putIfAbsent(part, next);
        if (existing >= 0) {
            return existing;
        }
        this.parts.add(part);
        return next;
    }

    void collectResources(Set<String> textures, Set<String> geometries) {
        textures.addAll(this.textures);
        geometries.addAll(this.geometries);
    }

    void resourceAliases(Map<String, String> textures, Map<String, String> geometries) {
        this.textureAliases = textures;
        this.geometryAliases = geometries;
    }

    void forEachString(Consumer<String> consumer) {
        for (Object part : this.parts) {
            if (part instanceof String text) {
                consumer.accept(text);
            }
        }
    }

    void protect(Path pack) {
        String prefix = "attachables/ce/t";
        String directory = prefix;
        for (int i = 1; Files.exists(pack.resolve(directory)) || this.hasDirectory(directory); i++) {
            directory = prefix + i;
        }
        this.protectedDirectory = directory + '/';
    }

    private boolean hasDirectory(String directory) {
        String first = this.owners.ceilingKey(directory + '/');
        return first != null && first.startsWith(directory + '/');
    }

    @Nullable
    String protectedPath(String path) {
        if (this.protectedDirectory == null || !path.startsWith("attachables/ce/")) {
            return null;
        }
        boolean file = path.endsWith(SUFFIX);
        Binding binding = this.owners.get(file ? path : path + SUFFIX);
        return binding == null ? null : this.protectedDirectory + Integer.toString(binding.number(), 36) + (file ? SUFFIX : "");
    }

    void rewriteWith(UnaryOperator<String> clientValues, Map<String, String> clientKeys) {
        this.clientValues = clientValues;
        this.clientKeys = clientKeys;
    }

    void forEach(EntryConsumer consumer) throws IOException {
        int last = -1;
        byte[] fields = null;
        for (Map.Entry<String, Binding> owner : this.owners.entrySet()) {
            Binding binding = owner.getValue();
            if (last != binding.template()) {
                fields = this.fields(binding.template());
                last = binding.template();
            }
            String path = owner.getKey();
            int slash = path.indexOf('/', DIRECTORY.length());
            String id = path.substring(DIRECTORY.length(), slash) + ':' + path.substring(slash + 1, path.length() - SUFFIX.length());
            String protectedId = this.clientValues == null ? null : this.clientValues.apply(id);
            String name = this.protectedDirectory != null && path.startsWith("attachables/ce/") ? this.protectedDirectory + Integer.toString(binding.number(), 36) + SUFFIX : path;
            byte[] identifier = GsonHelper.toString(new JsonPrimitive(protectedId == null ? id : protectedId)).getBytes(StandardCharsets.UTF_8);
            consumer.accept(name, new Encoded(identifier, fields));
        }
    }

    JsonObject description(int template) {
        JsonObject description = this.expand(template).getAsJsonObject();
        GsonHelper.replaceStringValues(description, "textures", this.textureAliases);
        GsonHelper.replaceStringValues(description, "geometry", this.geometryAliases);
        this.useScripts.trimUnused(description);
        if (this.clientValues != null) {
            GsonHelper.replaceStrings(description, this.clientValues, this.clientKeys);
        }
        return description;
    }

    private byte[] fields(int template) {
        StringWriter writer = new StringWriter();
        GsonHelper.writeJson(this.description(template), writer);
        return writer.toString().getBytes(StandardCharsets.UTF_8);
    }

    private JsonElement expand(int index) {
        Object part = this.parts.get(index);
        if (part instanceof String text) {
            return new JsonPrimitive(text);
        }
        if (part instanceof Literal literal) {
            return JsonParser.parseString(literal.json());
        }
        Sequence sequence = (Sequence) part;
        int[] children = sequence.children();
        if (sequence.object()) {
            JsonObject object = new JsonObject();
            for (int i = 0; i < children.length; i += 2) {
                object.add((String) this.parts.get(children[i]), this.expand(children[i + 1]));
            }
            return object;
        }
        JsonArray array = new JsonArray(children.length);
        for (int child : children) {
            array.add(this.expand(child));
        }
        return array;
    }

    private record Binding(int number, int template) {
    }

    record HeldHead(Key model, String material, int template) {
    }

    private record Literal(String json) {
    }

    // 子节点编号按 JSON 原顺序保存。哈希相同仍逐项比较，且对象和数组各自匹配。
    private record Sequence(boolean object, int[] children) {
        @Override
        public int hashCode() {
            return 31 * Boolean.hashCode(this.object) + Arrays.hashCode(this.children);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Sequence sequence && this.object == sequence.object && Arrays.equals(this.children, sequence.children);
        }
    }

    record Encoded(byte[] identifier, byte[] fields) {
        private static final byte[] HEADER = ("{\"format_version\":\"" + BedrockFormatVersions.ATTACHABLE + "\",\"minecraft:attachable\":{\"description\":{\"identifier\":").getBytes(StandardCharsets.US_ASCII);

        long size() {
            return (long) HEADER.length + this.identifier.length + this.fields.length + (this.fields.length == 2 ? 1 : 2);
        }

        void write(OutputStream output) throws IOException {
            output.write(HEADER);
            output.write(this.identifier);
            if (this.fields.length > 2) {
                output.write(',');
            }
            output.write(this.fields, 1, this.fields.length - 1);
            output.write('}');
            output.write('}');
        }
    }

    @FunctionalInterface
    interface EntryConsumer {
        void accept(String name, Encoded entry) throws IOException;
    }
}
