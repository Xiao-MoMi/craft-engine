package net.momirealms.craftengine.bedrock.geyser.entity;

import org.geysermc.geyser.api.entity.property.type.GeyserFloatEntityProperty;
import org.geysermc.geyser.api.entity.property.type.GeyserIntEntityProperty;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntityPropertiesEvent;
import org.geysermc.geyser.api.util.Identifier;

public final class GeyserPropertyRegistration {
    private final GeyserDefineEntityPropertiesEvent event;
    private final Identifier entity;
    private int registered;
    private String last;

    public GeyserPropertyRegistration(GeyserDefineEntityPropertiesEvent event, Identifier entity) {
        this.event = event;
        this.entity = entity;
    }

    public GeyserIntEntityProperty registerInteger(String name, int min, int max, int initial) {
        try {
            GeyserIntEntityProperty property = this.event.registerIntegerProperty(this.entity, Identifier.of(name), min, max, initial);
            this.registered++;
            this.last = name;
            return property;
        } catch (RuntimeException failure) {
            throw this.failure(name, failure);
        }
    }

    public GeyserFloatEntityProperty registerFloat(String name, float min, float max, float initial) {
        try {
            GeyserFloatEntityProperty property = this.event.registerFloatProperty(this.entity, Identifier.of(name), min, max, initial);
            this.registered++;
            this.last = name;
            return property;
        } catch (RuntimeException failure) {
            throw this.failure(name, failure);
        }
    }

    private IllegalStateException failure(String name, RuntimeException cause) {
        String lastProperty = this.last == null ? "" : ", last registered " + this.last;
        return new IllegalStateException("Failed to register property " + name + " for " + this.entity + " (" + this.registered + " completed" + lastProperty + ")", cause);
    }
}
