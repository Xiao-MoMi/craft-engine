package net.momirealms.craftengine.core.pack;

import java.nio.file.Path;

/**
 * The content directories of one pack or one of its enabled subpacks.
 */
public sealed class PackRoot permits Pack {
    private final Path folder;
    private final Path resourcePackFolder;
    private final Path configurationFolder;
    private final Path blueprintFolder;
    private final Path scriptFolder;

    PackRoot(Path folder) {
        this.folder = folder;
        this.resourcePackFolder = folder.resolve("resourcepack");
        this.configurationFolder = folder.resolve("configuration");
        this.blueprintFolder = folder.resolve("blueprint");
        this.scriptFolder = folder.resolve("script");
    }

    PackRoot(PackRoot root) {
        this.folder = root.folder;
        this.resourcePackFolder = root.resourcePackFolder;
        this.configurationFolder = root.configurationFolder;
        this.blueprintFolder = root.blueprintFolder;
        this.scriptFolder = root.scriptFolder;
    }

    public Path folder() {
        return this.folder;
    }

    public Path resourcePackFolder() {
        return this.resourcePackFolder;
    }

    public Path configurationFolder() {
        return this.configurationFolder;
    }

    public Path blueprintFolder() {
        return this.blueprintFolder;
    }

    public Path scriptFolder() {
        return this.scriptFolder;
    }
}
