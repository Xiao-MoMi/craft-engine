package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtMapBuilder;
import org.cloudburstmc.nbt.NbtType;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.geysermc.geyser.translator.level.block.entity.SkullBlockEntityTranslator;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.ResolvableProfile;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class GeyserShelfHeads {
    private GeyserShelfHeads() {
    }

    static void apply(GeyserPlayer player, NbtMapBuilder target, NbtMap source) {
        GeyserHeadItemViews heads = player.items().heads();
        List<?> items = (List<?>) target.get("Items");
        NbtMap[] updated = null;
        for (int slot = 0; slot < items.size(); slot++) {
            NbtMap item = (NbtMap) items.get(slot);
            String id = item.getString("Name");
            if (!heads.isWorldHead(id)) {
                continue;
            }
            ItemDefinition head = heads.worldHead(player, id, profile(source, slot));
            if (head == null || id.equals(head.getIdentifier())) {
                continue;
            }
            if (updated == null) {
                updated = items.toArray(NbtMap[]::new);
            }
            updated[slot] = item.toBuilder().putString("Name", head.getIdentifier()).build();
        }
        if (updated != null) {
            target.putList("Items", NbtType.COMPOUND, updated);
        }
    }

    @Nullable
    private static ResolvableProfile profile(NbtMap source, int slot) {
        // 基岩版按下标排列三格，Java 版只发送有物品的 Slot。
        List<NbtMap> stacks = source.getList("Items", NbtType.COMPOUND);
        for (int i = stacks.size() - 1; i >= 0; i--) {
            NbtMap stack = stacks.get(i);
            if (stack.getByte("Slot") == slot) {
                NbtMap profile = stack.getCompound("components").getCompound("minecraft:profile");
                return profile.isEmpty() || profile.containsKey("texture") ? null : SkullBlockEntityTranslator.parseResolvableProfile(profile);
            }
        }
        return null;
    }
}
