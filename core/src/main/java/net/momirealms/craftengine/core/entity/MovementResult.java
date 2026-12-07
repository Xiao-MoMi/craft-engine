package net.momirealms.craftengine.core.entity;

import net.momirealms.craftengine.core.world.Vec3d;

public record MovementResult(Vec3d displacement, boolean blockedX, boolean blockedY, boolean blockedZ, boolean onGround) {
}
