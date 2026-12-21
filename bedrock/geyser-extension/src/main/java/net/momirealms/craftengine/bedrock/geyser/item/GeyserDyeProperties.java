package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.geyser.entity.GeyserPropertyRegistration;
import org.geysermc.geyser.api.entity.property.BatchPropertyUpdater;
import org.geysermc.geyser.api.entity.property.type.GeyserIntEntityProperty;

public record GeyserDyeProperties(GeyserIntEntityProperty red, GeyserIntEntityProperty greenBlue) {

    public static GeyserDyeProperties register(GeyserPropertyRegistration properties, String name) {
        // 将 RGB 拆成 8 位与 16 位，两项都处于基岩实体整型属性的精确范围内。红色通道为 -1 表示未染色。
        GeyserIntEntityProperty red = properties.registerInteger(name + "_r", -1, 255, -1);
        GeyserIntEntityProperty greenBlue = properties.registerInteger(name + "_gb", 0, 65535, 0);
        return new GeyserDyeProperties(red, greenBlue);
    }

    public void write(BatchPropertyUpdater batch, int rgb) {
        batch.update(this.red, rgb < 0 ? -1 : rgb >>> 16);
        batch.update(this.greenBlue, rgb < 0 ? 0 : rgb & 65535);
    }
}
