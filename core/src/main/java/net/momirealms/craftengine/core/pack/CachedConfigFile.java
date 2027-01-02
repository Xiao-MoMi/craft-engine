package net.momirealms.craftengine.core.pack;

import java.util.Map;

record CachedConfigFile(Map<String, Object> config, long lastModified, long size) {
}
