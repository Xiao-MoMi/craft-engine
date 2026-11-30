package net.momirealms.craftengine.bukkit.plugin.agent;

import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerChunkCacheProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerLevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.piston.PistonBaseBlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.piston.PistonStructureResolverProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy.BlockStateBaseProxy;

import java.util.List;
import java.util.Set;

final class PistonMove {
    static ClientPistonStructure predictor;
    private static final ThreadLocal<PistonMove> CURRENT = ThreadLocal.withInitial(PistonMove::new);
    private Object level;
    private Object pos;
    private Object facing;
    private boolean extending;
    private boolean checking;
    private boolean mismatch;
    private Object serverStructure;
    private Object clientStructure;
    private PistonMove parent;

    static Object begin(Object level, Object pos, Object facing, boolean extending) {
        PistonMove move = CURRENT.get();
        if (move.level != null) {
            PistonMove nested = new PistonMove();
            nested.parent = move;
            CURRENT.set(nested);
            move = nested;
        }
        move.level = level;
        move.pos = pos;
        move.facing = facing;
        move.extending = extending;
        return move;
    }

    static void rejected(Object raw, Object level, Object pos, Object direction, Object attachment) {
        PistonMove move = CURRENT.get();
        if (move.checking && !move.mismatch && move.level == level) {
            Object visual = ClientPistonStructure.visualState(raw);
            move.mismatch = !BlockStateBaseProxy.INSTANCE.isAir(visual) && PistonBaseBlockProxy.INSTANCE.isPushable(visual, level, pos, direction, false, attachment);
        }
    }

    static boolean resolve(Object resolver) {
        PistonMove move = CURRENT.get();
        move.checking = true;
        boolean resolved;
        try {
            resolved = PistonStructureResolverProxy.INSTANCE.resolve(resolver);
        } finally {
            move.checking = false;
        }
        if (move.mismatch && (resolved || !move.extending)) {
            try {
                move.clientStructure = predictor.predict(move.level, move.pos, move.facing, move.extending);
                if (resolved) {
                    move.serverStructure = resolver;
                }
            } catch (Throwable t) {
                CraftEngine.instance().logger().warn("Failed to resolve client piston attachment movement", t);
            }
        }
        return resolved;
    }

    static void finish(Object scope, boolean moved, boolean completed) {
        PistonMove move = (PistonMove) scope;
        try {
            // Vanilla also broadcasts a sticky retraction when the attempted pull failed or was cancelled.
            if (!moved) {
                if (move.extending) {
                    return;
                }
                move.serverStructure = null;
            }
            if (completed && (move.clientStructure != null || move.serverStructure != null)) {
                move.correct();
            }
        } catch (Throwable t) {
            CraftEngine.instance().logger().warn("Failed to correct client piston attachment movement", t);
        } finally {
            move.level = null;
            move.pos = null;
            move.facing = null;
            move.mismatch = false;
            move.serverStructure = null;
            move.clientStructure = null;
            if (move.parent != null) {
                CURRENT.set(move.parent);
                move.parent = null;
            }
        }
    }

    private void correct() throws Throwable {
        PistonStructureResolverProxy resolver = PistonStructureResolverProxy.INSTANCE;
        List<?> serverMoved = this.serverStructure == null ? List.of() : resolver.getToPush(this.serverStructure);
        List<?> serverDestroyed = this.serverStructure == null ? List.of() : resolver.getToDestroy(this.serverStructure);
        List<?> clientMoved = this.clientStructure == null ? List.of() : predictor.moved(this.clientStructure);
        List<?> clientDestroyed = this.clientStructure == null ? List.of() : predictor.destroyed(this.clientStructure);
        Object direction = this.extending ? this.facing : DirectionProxy.INSTANCE.getOpposite(this.facing);
        Set<Object> changed = new ObjectOpenHashSet<>();
        // Compare moves, not just occupied positions: the destination of one block can be another block's origin.
        addDifference(changed, clientMoved, serverMoved, direction);
        addDifference(changed, serverMoved, clientMoved, direction);
        addDifference(changed, clientDestroyed, serverDestroyed, null);
        addDifference(changed, serverDestroyed, clientDestroyed, null);
        Object chunks = ServerLevelProxy.INSTANCE.getChunkSource(this.level);
        for (Object position : changed) {
            ServerChunkCacheProxy.INSTANCE.blockChanged(chunks, position);
        }
    }

    private static void addDifference(Set<Object> changed, List<?> from, List<?> other, Object direction) {
        for (int i = 0; i < from.size(); i++) {
            Object pos = from.get(i);
            if (!other.contains(pos)) {
                changed.add(pos);
                if (direction != null) {
                    changed.add(BlockPosProxy.INSTANCE.relative(pos, direction));
                }
            }
        }
    }
}
