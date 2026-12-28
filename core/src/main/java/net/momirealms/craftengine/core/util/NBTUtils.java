package net.momirealms.craftengine.core.util;

import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.NBT;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class NBTUtils {

    private NBTUtils() {
    }

    public static void writeCompressed(CompoundTag nbt, OutputStream stream) throws IOException {
        try (DataOutputStream dataoutputstream = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(stream)))) {
            NBT.writeCompound(nbt, dataoutputstream, true);
        }
    }

    public static void writeCompressedAtomically(CompoundTag nbt, Path path) throws IOException {
        Path temporary = Files.createTempFile(path.toAbsolutePath().getParent(), ".structure-", ".tmp");
        try {
            writeCompressed(nbt, Files.newOutputStream(temporary, LinkOption.NOFOLLOW_LINKS));
            if (!nbt.equals(readCompressed(Files.newInputStream(temporary, LinkOption.NOFOLLOW_LINKS)))) {
                throw new IOException("Failed to verify structure data for " + path);
            }
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static CompoundTag readCompressed(InputStream stream) throws IOException {
        try (DataInputStream datainputstream = new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)))) {
            return NBT.readCompound(datainputstream, true);
        }
    }
}
