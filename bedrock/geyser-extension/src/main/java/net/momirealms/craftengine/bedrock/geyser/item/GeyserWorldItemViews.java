package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayerManager;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtMapBuilder;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.item.Items;
import org.geysermc.geyser.level.block.type.BlockState;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.level.block.entity.BlockEntityTranslator;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.EntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.ObjectEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.level.block.BlockEntityType;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEntityDataPacket;

import java.util.function.Supplier;

public final class GeyserWorldItemViews {
    static final String WORLD_HEAD = "world_head";
    private static final ThreadLocal<String> VIEW = new ThreadLocal<>();
    private BlockEntityTranslator shelf;
    private BlockEntityTranslator shelfWrapper;

    static boolean matches(String view) {
        return view.equals(VIEW.get());
    }

    private static void inView(String view, Runnable translate) {
        inView(view, () -> {
            translate.run();
            return null;
        });
    }

    static <T> T inView(String view, Supplier<T> translate) {
        String previous = VIEW.get();
        VIEW.set(view);
        try {
            return translate.get();
        } finally {
            VIEW.set(previous);
        }
    }

    void installShelf(GeyserPlayerManager players) {
        if (this.shelfWrapper != null) {
            return;
        }
        BlockEntityTranslator original = Registries.BLOCK_ENTITIES.get(BlockEntityType.SHELF);
        assert original != null;
        this.shelf = original;
        this.shelfWrapper = new BlockEntityTranslator() {
            @Override
            public void translateTag(GeyserSession session, NbtMapBuilder target, NbtMap source, BlockState state) {
                inView("ON_SHELF", () -> original.translateTag(session, target, source, state));
                GeyserPlayer player = players.get(session);
                if (player != null && player.items() != null) {
                    GeyserShelfHeads.apply(player, target, source);
                }
            }
        };
        Registries.BLOCK_ENTITIES.register(BlockEntityType.SHELF, this.shelfWrapper);
    }

    public static void translateMetadata(GeyserPlayer player, ClientboundSetEntityDataPacket packet, PacketTranslator<ClientboundSetEntityDataPacket> original) {
        GeyserSession session = player.session();
        Entity entity = session.getEntityCache().getEntityByJavaId(packet.getEntityId());
        EntityType type = entity == null ? null : entity.getEntityType();
        if (type == EntityType.ITEM) {
            inView("GROUND", () -> translateItem(player, packet, original));
        } else if (type == EntityType.ITEM_FRAME || type == EntityType.GLOW_ITEM_FRAME) {
            inView("FIXED", () -> translateItem(player, packet, original));
        } else {
            original.translate(session, packet);
        }
    }

    private static void translateItem(GeyserPlayer player, ClientboundSetEntityDataPacket packet, PacketTranslator<ClientboundSetEntityDataPacket> original) {
        EntityMetadata<?, ?>[] metadata = packet.getMetadata();
        for (int i = 0; i < metadata.length; i++) {
            EntityMetadata<?, ?> entry = metadata[i];
            if (entry.getType() != MetadataTypes.ITEM_STACK || !(entry.getValue() instanceof ItemStack item) || item.getId() != Items.PLAYER_HEAD.javaId()) {
                continue;
            }
            ItemStack head = player.items().entityHead(player, item);
            if (head != null) {
                // 在 Geyser 比较掉落物或缓存展示框之前换肤，只改当前查看者的物品副本。
                EntityMetadata<?, ?>[] copy = metadata.clone();
                copy[i] = new ObjectEntityMetadata<>(entry.getId(), MetadataTypes.ITEM_STACK, head);
                inView(WORLD_HEAD, () -> original.translate(player.session(), packet.withMetadata(copy)));
                return;
            }
            break;
        }
        original.translate(player.session(), packet);
    }

    void uninstallShelf() {
        if (this.shelfWrapper != null) {
            Registries.BLOCK_ENTITIES.get().replace(BlockEntityType.SHELF, this.shelfWrapper, this.shelf);
            this.shelfWrapper = null;
            this.shelf = null;
        }
    }
}
