package net.momirealms.craftengine.core.pack;

import net.momirealms.craftengine.core.item.network.ItemModelMappings;
import net.momirealms.craftengine.core.util.ZipUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public record PackZipRequest(Path source, Path output, boolean protection, boolean storePng, boolean storeOgg) {
    public PackZipRequest(Path source, Path output, boolean protection, boolean storePng) {
        this(source, output, protection, storePng, false);
    }

    public PackZipRequest(Path source, Path output, boolean protection) {
        this(source, output, protection, false);
    }

    void write(ZipGenerator writer) throws IOException {
        Path directory = Files.createDirectories(this.output.toAbsolutePath().getParent());
        Path temporary = Files.createTempFile(directory, ".pack-", ".zip");
        boolean success = false;
        try {
            writer.generate(new PackZipRequest(this.source, temporary, this.protection, this.storePng, this.storeOgg));
            if (Files.size(temporary) == 0) {
                throw new IOException("No resource pack was written: " + this.output);
            }
            Files.move(temporary, this.output, StandardCopyOption.REPLACE_EXISTING);
            success = true;
        } finally {
            ItemModelMappings.finishGeneration(success);
            Files.deleteIfExists(temporary);
        }
    }

    public void writeStandardZip() throws IOException {
        ZipUtils.compress(this.source, this.output, this.storePng, this.storeOgg, true);
    }
}
