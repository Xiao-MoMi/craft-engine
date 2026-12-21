package net.momirealms.craftengine.bedrock;

public record BedrockPackMetadata(String name, String description) {
    public static final BedrockPackMetadata MAIN = new BedrockPackMetadata("CraftEngine Main Pack", "Generated from the Java resource pack");
    public static final BedrockPackMetadata SHARED = new BedrockPackMetadata("CraftEngine Shared Pack", "Inventory layouts and shared head textures");
    public static final BedrockPackMetadata VIEWER = new BedrockPackMetadata("CraftEngine Skin Pack", "Your head and portrait textures");
}
