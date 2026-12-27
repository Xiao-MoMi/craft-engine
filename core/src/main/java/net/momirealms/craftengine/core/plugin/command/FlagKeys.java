package net.momirealms.craftengine.core.plugin.command;

public final class FlagKeys {
    private FlagKeys() {}

    public static final String SILENT = "silent";
    public static final CommandFlag<Void> SILENT_FLAG = CommandFlag.of(SILENT, "s");
    public static final String TO_INVENTORY = "to-inventory";
    public static final CommandFlag<Void> TO_INVENTORY_FLAG = CommandFlag.of(TO_INVENTORY);
    public static final String MATCH_TAG = "match-tag";
    public static final CommandFlag<Void> MATCH_TAG_FLAG = CommandFlag.of(MATCH_TAG);
    public static final String CLIENT_SIDE = "client-side";
    public static final CommandFlag<Void> CLIENT_SIDE_FLAG = CommandFlag.of(CLIENT_SIDE);
}
