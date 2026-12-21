package net.momirealms.craftengine.core.pack;

import net.momirealms.craftengine.core.util.ZipUtils;

import java.io.IOException;
import java.nio.file.Path;

public record PackZipRequest(Path source, Path output, boolean protection, boolean storePng, boolean storeOgg) {
    public PackZipRequest(Path source, Path output, boolean protection, boolean storePng) {
        this(source, output, protection, storePng, false);
    }

    public PackZipRequest(Path source, Path output, boolean protection) {
        this(source, output, protection, false);
    }

    public void writeStandardZip() throws IOException {
        ZipUtils.compress(this.source, this.output, this.storePng, this.storeOgg, true);
    }
}
