package net.momirealms.craftengine.core.world.chunk.serialization;

import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.craftengine.core.world.chunk.CESection;
import net.momirealms.craftengine.core.world.chunk.storage.ChunkFactory;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.ListTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

public final class DefaultChunkSerializer {
    private DefaultChunkSerializer() {}

    @Nullable
    public static CompoundTag serialize(@NotNull CEChunk chunk) {
        ListTag sections = serializeSections(chunk.sections());
        if (sections.isEmpty()) {
            return null;
        }
        ListTag entities = DefaultBlockEntitySerializer.serialize(chunk.blockEntities());
        return assemble(sections, entities, chunk.constantBlockEntityRendererPositions());
    }

    @NotNull
    public static Supplier<@Nullable CompoundTag> snapshot(@NotNull CEChunk chunk) {
        // 只复制压缩存储和调色板。方块实体需要在区块所属线程读取，后台不再访问在线区块。
        CESection[] live = chunk.sections();
        CESection[] copies = new CESection[live.length];
        int count = 0;
        for (CESection section : live) {
            if (!section.isEmpty()) {
                copies[count++] = section.copy();
            }
        }
        if (count == 0) {
            return () -> null;
        }
        ListTag entities = DefaultBlockEntitySerializer.serialize(chunk.blockEntities());
        List<BlockPos> renderers = chunk.constantBlockEntityRendererPositions();
        return () -> assemble(serializeSections(copies), entities, renderers);
    }

    private static ListTag serializeSections(CESection[] ceSections) {
        ListTag sections = new ListTag();
        for (CESection ceSection : ceSections) {
            if (ceSection != null && !ceSection.isEmpty()) {
                sections.add(DefaultSectionSerializer.serialize(ceSection));
            }
        }
        return sections;
    }

    private static CompoundTag assemble(ListTag sections, ListTag blockEntities, List<BlockPos> renderers) {
        CompoundTag chunkNbt = new CompoundTag();
        chunkNbt.put("sections", sections);
        if (!blockEntities.isEmpty()) {
            chunkNbt.put("block_entities", blockEntities);
        }
        if (!renderers.isEmpty()) {
            chunkNbt.put("block_entity_renderers", DefaultBlockEntityRendererSerializer.serialize(renderers));
        }
        return chunkNbt;
    }

    @NotNull
    public static CEChunk deserialize(ChunkFactory factory, @NotNull CEWorld world, @NotNull ChunkPos pos, @NotNull CompoundTag chunkNbt) {
        return deserialize(factory, world, pos, chunkNbt, true);
    }

    @NotNull
    public static CEChunk deserialize(ChunkFactory factory, @NotNull CEWorld world, @NotNull ChunkPos pos, @NotNull CompoundTag chunkNbt, boolean copyStorage) {
        ListTag sections = chunkNbt.getList("sections");
        CESection[] sectionArray = new CESection[world.worldHeight().getSectionsCount()];
        for (int i = 0, size = sections.size(); i < size; ++i) {
            CompoundTag sectionTag = sections.getCompound(i);
            CESection ceSection = DefaultSectionSerializer.deserialize(sectionTag, copyStorage);
            if (ceSection != null) {
                int sectionIndex = world.worldHeight().getSectionIndexFromSectionY(ceSection.sectionY);
                if (sectionIndex >= 0 && sectionIndex < sectionArray.length) {
                    sectionArray[sectionIndex] = ceSection;
                }
            }
        }
        ListTag blockEntities = chunkNbt.getList("block_entities");
        ListTag blockEntityRenders = chunkNbt.getList("block_entity_renderers");
        return factory.create(world, pos, sectionArray, blockEntities, blockEntityRenders);
    }
}
