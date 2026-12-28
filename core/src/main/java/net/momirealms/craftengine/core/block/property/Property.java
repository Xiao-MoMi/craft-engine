package net.momirealms.craftengine.core.block.property;

import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@SuppressWarnings("unchecked")
public abstract class Property<T extends Comparable<T>> {
    private static final AtomicInteger ID_GENERATOR = new AtomicInteger();
    private static final ConcurrentHashMap<Identity, Integer> IDS = new ConcurrentHashMap<>();
    private final Class<T> clazz;
    private final String name;
    private final int id;
    private final T defaultValue;
    private T[] byId;
    private int defaultValueIndex;

    Property(String name, Class<T> clazz, T defaultValue, Object domain) {
        this.clazz = clazz;
        this.name = name;
        this.id = IDS.computeIfAbsent(new Identity(this.getClass(), name, clazz, domain), ignored -> ID_GENERATOR.getAndIncrement());
        this.defaultValue = defaultValue;
    }

    private record Identity(Class<?> propertyType, String name, Class<?> valueType, Object domain) {
    }

    public T defaultValue() {
        return this.defaultValue;
    }

    public int defaultValueIndex() {
        return this.defaultValueIndex;
    }

    public int id() {
        return this.id;
    }

    public T byId(int id) {
        final T[] byId = this.byId;
        return id < 0 || id >= byId.length ? null : this.byId[id];
    }

    protected void setById(T[] byId) {
        if (this.byId != null) {
            throw new IllegalStateException();
        }
        this.byId = byId;
        this.defaultValueIndex = indexOf(this.defaultValue);
    }

    public Value<T> value(T value) {
        return new Value<>(this, value);
    }

    public abstract int idFor(T value);

    public abstract String valueName(T value);

    public abstract List<T> possibleValues();

    public abstract Optional<T> optional(String valueName);

    public abstract Optional<Tag> createOptionalTag(String valueName);

    public abstract Tag pack(T value);

    public int indexOf(Tag tag) {
        return indexOf(unpack(tag));
    }

    @Nullable
    public abstract T valueByName(String name);

    public abstract int indexOf(T value);

    public abstract T unpack(Tag tag);

    public String name() {
        return this.name;
    }

    public Class<T> valueClass() {
        return this.clazz;
    }

    @Override
    public boolean equals(Object object) {
        return object == this || (object instanceof Property<?> other && this.id == other.id);
    }

    @Override
    public int hashCode() {
        return this.id;
    }

    public record Value<T extends Comparable<T>>(Property<T> property, T value) {
        public Value(Property<T> property, T value) {
            if (!property.possibleValues().contains(value)) {
                throw new IllegalArgumentException("Value " + value + " does not belong to property " + property);
            } else {
                this.property = property;
                this.value = value;
            }
        }

        @Override
        public @NotNull String toString() {
            return this.property.name + "=" + this.property.valueName(this.value);
        }
    }

    @SuppressWarnings("unchecked")
    public static <T extends Comparable<T>> String formatValue(Property<T> property, Comparable<?> value) {
        return property.valueName((T) value);
    }

    @Override
    public String toString() {
        return this.getClass().getSimpleName() + "{clazz=" + this.clazz + ", name='" + this.name + "', values=" + this.possibleValues() + '}';
    }
}
