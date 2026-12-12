package net.momirealms.craftengine.bukkit.compatibility.worldedit;

import com.sk89q.worldedit.bukkit.adapter.BukkitImplAdapter;
import com.sk89q.worldedit.world.block.BaseBlock;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.dynamic.loading.ClassLoadingStrategy;
import net.bytebuddy.implementation.MethodCall;
import net.momirealms.craftengine.bukkit.world.BukkitWorldManager;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import org.bukkit.Location;

import java.lang.invoke.MethodHandles;

import static net.bytebuddy.matcher.ElementMatchers.isDeclaredBy;
import static net.bytebuddy.matcher.ElementMatchers.named;
import static net.bytebuddy.matcher.ElementMatchers.not;
import static net.bytebuddy.matcher.ElementMatchers.takesArguments;

@SuppressWarnings("rawtypes")
class WorldEditAdapter {
    final BukkitImplAdapter delegate;
    private final WorldEditIntegration integration;

    WorldEditAdapter(BukkitImplAdapter delegate, WorldEditIntegration integration) {
        this.delegate = delegate;
        this.integration = integration;
    }

    static BukkitImplAdapter wrap(BukkitImplAdapter delegate, WorldEditIntegration integration) throws ReflectiveOperationException {
        // WE 各版本的适配器接口不同，除 getFullBlock 外全部按运行时签名直接转发。
        Class<? extends WorldEditAdapter> type = new ByteBuddy().subclass(WorldEditAdapter.class)
                .implement(BukkitImplAdapter.class)
                .method(isDeclaredBy(BukkitImplAdapter.class).and(not(named("getFullBlock").and(takesArguments(Location.class)))))
                .intercept(MethodCall.invokeSelf().onField("delegate").withAllArguments())
                .make().load(WorldEditAdapter.class.getClassLoader(), ClassLoadingStrategy.UsingLookup.of(MethodHandles.lookup())).getLoaded();
        return (BukkitImplAdapter) type.getDeclaredConstructor(BukkitImplAdapter.class, WorldEditIntegration.class).newInstance(delegate, integration);
    }

    public final BaseBlock getFullBlock(Location location) {
        // EditSession.getFullBlock 直接从世界读取，不经过 EditSessionEvent 的 Extent。
        BaseBlock block = this.delegate.getFullBlock(location);
        ImmutableBlockState state = this.integration.customState(block.getBlockType());
        if (state == null || !state.hasBlockEntity() || !BukkitWorldManager.instance().initialized()) {
            return block;
        }
        CEWorld world = BukkitWorldManager.instance().getStorageWorld(location.getWorld());
        if (world == null) {
            return block;
        }
        int x = location.getBlockX();
        int z = location.getBlockZ();
        CEChunk chunk = world.getChunkAtIfLoaded(x >> 4, z >> 4);
        if (chunk == null) {
            return block;
        }
        BlockEntity entity = chunk.getBlockEntity(new BlockPos(x, location.getBlockY(), z), false);
        return entity != null && entity.blockState().owner() == state.owner() ? block.toBaseBlock(WorldEditBlockEntityData.snapshot(entity)) : block;
    }
}
