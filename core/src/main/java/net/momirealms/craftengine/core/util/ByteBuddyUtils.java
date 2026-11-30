package net.momirealms.craftengine.core.util;

public final class ByteBuddyUtils {

    private ByteBuddyUtils() {
    }

    public static void configureUnsafeInjection() {
        int javaVersion = Runtime.version().feature();
        if (javaVersion >= 25) {
            System.getProperties().putIfAbsent("net.momirealms.craftengine.libraries.bytebuddy.safe", Boolean.toString(javaVersion == 25));
        }
    }
}
