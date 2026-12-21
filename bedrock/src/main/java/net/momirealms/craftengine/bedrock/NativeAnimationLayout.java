package net.momirealms.craftengine.bedrock;

public enum NativeAnimationLayout {
    STANDARD(2),
    REPLAYABLE(3);

    private static final int PROPERTY_BITS = 18;
    public static final int PROPERTY_MAX = (1 << PROPERTY_BITS) - 1;
    private final int bits;
    private final int slots;

    NativeAnimationLayout(int bits) {
        this.bits = bits;
        this.slots = PROPERTY_BITS / bits;
    }

    public static NativeAnimationLayout forModel(String id) {
        return id.startsWith("bettermodel:") ? REPLAYABLE : STANDARD;
    }

    public int bits() {
        return this.bits;
    }

    public int propertyCount(int animations) {
        return Math.ceilDiv(animations, this.slots);
    }

    public int propertyIndex(int index) {
        return index / this.slots;
    }

    public int shift(int index) {
        return index % this.slots * this.bits;
    }
}
