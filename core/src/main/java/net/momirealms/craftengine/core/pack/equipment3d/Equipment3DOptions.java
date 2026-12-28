package net.momirealms.craftengine.core.pack.equipment3d;

public record Equipment3DOptions(boolean generateCoreShaders, boolean reducedDrawCalls, boolean emfEtf, boolean exportHelmetAsArmor) {

    public Equipment3DOptions(boolean generateCoreShaders, boolean reducedDrawCalls, boolean emfEtf) {
        this(generateCoreShaders, reducedDrawCalls, emfEtf, false);
    }
}
