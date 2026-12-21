package net.momirealms.craftengine.core.registry;

import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourceKey;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Function;

public final class BlockRegistry<T> extends AbstractMappedRegistry<T> {

    public BlockRegistry(ResourceKey<? extends Registry<T>> key, int expectedSize) {
        super(key, expectedSize, true);
    }

    @Override
    public synchronized Holder.Reference<T> getOrRegisterForHolder(ResourceKey<T> key) {
        Holder.Reference<T> holder = super.byResourceKey.get(key);
        return holder != null ? holder : this.registerForHolder(key);
    }

    public Holder.Reference<T> getOrRegister(Key id, Function<Holder.Reference<T>, T> factory) {
        Holder.Reference<T> holder = super.byIdentifier.get(id);
        if (holder != null && holder.isBound()) {
            return holder;
        }
        return this.bind(id, factory, false);
    }

    public Holder.Reference<T> registerOrReplace(Key id, Function<Holder.Reference<T>, T> factory) {
        return this.bind(id, factory, true);
    }

    private synchronized Holder.Reference<T> bind(Key id, Function<Holder.Reference<T>, T> factory, boolean replace) {
        Holder.Reference<T> holder = super.byIdentifier.get(id);
        if (holder == null) {
            // 新建的 holder 必须绑定完成后才能被无锁读取。
            holder = Holder.Reference.create(this, ResourceKey.create(super.key.location(), id));
            holder.bindValue(Objects.requireNonNull(factory.apply(holder)));
            this.publish(holder);
        } else {
            synchronized (holder) {
                if (replace || !holder.isBound()) {
                    holder.bindValue(Objects.requireNonNull(factory.apply(holder)));
                }
            }
        }
        return holder;
    }

    @Override
    public Holder.Reference<T> registerForHolder(ResourceKey<T> key) {
        return this.register(key, null);
    }

    @Override
    public synchronized Holder.Reference<T> register(ResourceKey<T> key, @Nullable T value) {
        Objects.requireNonNull(key);
        if (!key.registry().equals(super.key.location())) {
            throw new IllegalStateException(key + " is not allowed to be registered in " + super.key);
        }
        if (super.byIdentifier.containsKey(key.location())) {
            throw new IllegalStateException("Adding duplicate key '" + key + "' to registry");
        }
        Holder.Reference<T> holder = new Holder.Reference<>(this, key, value);
        this.publish(holder);
        return holder;
    }

    private void publish(Holder.Reference<T> holder) {
        ResourceKey<T> key = holder.key();
        super.byResourceKey.put(key, holder);
        super.byId.add(holder);
        super.byIdentifier.put(key.location(), holder);
    }

    @Override
    public int getId(@Nullable T value) {
        throw new UnsupportedOperationException("getId is not supported for dynamic bound registry");
    }

    @Override
    public Key getKey(T value) {
        throw new UnsupportedOperationException("getKey is not supported for dynamic bound registry");
    }
}
