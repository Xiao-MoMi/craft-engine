package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.MinecraftVersion;
import net.momirealms.craftengine.core.util.PngOptimizer;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Iterator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

final class Equipment3DShaders {
    static final List<MinecraftVersion> VERSIONS = List.of(MinecraftVersion.V1_21_6, MinecraftVersion.V26_1, MinecraftVersion.V26_2, MinecraftVersion.V26_3, MinecraftVersion.V26_4);
    static final String SHADERS = "assets/minecraft/shaders";
    private static final String PACK = "/resources/equipment3d/resourcepack/";

    private Equipment3DShaders() {
    }

    static void write(Function<MinecraftVersion, Path> roots, Features features) throws IOException {
        String defines = features.defines();
        for (MinecraftVersion version : VERSIONS) {
            Path root = roots.apply(version);
            if (root == null) {
                break;
            }
            // 从 26.3 起，兼容版顶点着色器也会引入 equipment3d_entity.glsl，宏定义统一写入这个公共文件
            String vertex = version.isBelow(MinecraftVersion.V26_3) ? "entity.vsh" : "equipment3d_entity.glsl";
            copyShaders(PACK + "ce_overlay_" + version.packFormat().asString() + "/" + SHADERS + "/", root.resolve(SHADERS), vertex, defines);
        }
    }

    private static void copyShaders(String source, Path output, String vertex, String defines) throws IOException {
        JsonObject index = GsonHelper.readJsonFromResource(source + "_index.json").getAsJsonObject();
        Files.createDirectories(output);
        for (JsonElement directory : index.getAsJsonArray("directory")) {
            String name = directory.getAsString();
            copyShaders(source + name + "/", output.resolve(name), vertex, defines);
        }
        for (JsonElement file : index.getAsJsonArray("file")) {
            String name = file.getAsString();
            // 顶点和片元着色器使用相同的宏定义，确保两个阶段的输入输出变量匹配
            copy(source + name, output.resolve(name), name.equals("entity.fsh") || name.equals(vertex) ? defines : "");
        }
    }

    private static void copy(String resource, Path path, String defines) throws IOException {
        try (InputStream input = Equipment3DShaders.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IOException("Missing bundled 3D equipment shader " + resource);
            }
            if (!defines.isEmpty()) {
                String shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                // GLSL 要求 #version 位于其他预处理指令之前
                int index = shader.startsWith("#version") ? shader.indexOf('\n') + 1 : 0;
                Files.writeString(path, shader.substring(0, index) + defines + shader.substring(index));
            } else {
                Files.copy(input, path, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    static final class Features {
        private static final Rectangle FIRST_PIXEL = new Rectangle(1, 1);
        private boolean neighbours;
        private int flags;

        void includeExisting(Path root) {
            if (!Files.isDirectory(root)) {
                return;
            }
            // 基础包或覆盖层中的预制装备可能用到当前蓝图未使用的功能，发现预制装备或无法完成检查时保留全部功能
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(root)) {
                for (Path entry : entries) {
                    Path assets = entry.getFileName().toString().equals("assets") ? entry : entry.resolve("assets");
                    if (!Files.isDirectory(assets)) {
                        continue;
                    }
                    try (DirectoryStream<Path> namespaces = Files.newDirectoryStream(assets)) {
                        for (Path namespace : namespaces) {
                            if (hasPrebuiltLayers(namespace.resolve("textures/entity/equipment"))) {
                                this.enableAll();
                                return;
                            }
                        }
                    }
                }
            } catch (IOException | DirectoryIteratorException | UncheckedIOException ignored) {
                this.enableAll();
            }
        }

        private static boolean hasPrebuiltLayers(Path directory) throws IOException {
            if (!Files.isDirectory(directory)) {
                return false;
            }
            try (Stream<Path> files = Files.walk(directory)) {
                Iterator<Path> paths = files.iterator();
                while (paths.hasNext()) {
                    Path file = paths.next();
                    if (file.getFileName().toString().endsWith(".png")) {
                        try (InputStream input = Files.newInputStream(file)) {
                            BufferedImage pixel = PngOptimizer.readPng(input, FIRST_PIXEL);
                            if (pixel == null || pixel.getRGB(0, 0) == Equipment3DLayer.MARKER) {
                                return true;
                            }
                        }
                    }
                }
            }
            return false;
        }

        private void enableAll() {
            this.neighbours = true;
            this.flags = Equipment3DLayer.HAS_ANIMATION | Equipment3DLayer.HAS_MASK;
        }

        void accept(String layer, Equipment3DImage image) {
            this.neighbours = this.neighbours || Equipment3DProfile.neighbourLookup(layer);
            int[] pixels = image.pixels();
            // 读取贴图头部记录的载体数量，汇总各载体控制字中的动画和遮罩标志
            int count = pixels[1] >>> 8 & 63;
            for (int i = 0; i < count; i++) {
                this.flags |= pixels[Equipment3DLayer.HEADER + i] >>> 8 & 255;
            }
        }

        String defines() {
            StringBuilder defines = new StringBuilder();
            if (!this.neighbours) {
                defines.append("#define EQUIPMENT3D_NO_NEIGHBOURS\n");
            }
            if ((this.flags & Equipment3DLayer.HAS_ANIMATION) == 0) {
                defines.append("#define EQUIPMENT3D_NO_ANIMATION\n");
            }
            if ((this.flags & Equipment3DLayer.HAS_MASK) == 0) {
                defines.append("#define EQUIPMENT3D_NO_MASKS\n");
            }
            return defines.toString();
        }
    }
}
