package net.momirealms.craftengine.bukkit.world.chunk;

import net.momirealms.craftengine.bukkit.plugin.injector.WorldStorageInjector;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.craftengine.core.world.chunk.CESection;
import net.momirealms.craftengine.core.world.chunk.Chunk;
import net.momirealms.craftengine.core.world.chunk.InjectedStorage;
import net.momirealms.craftengine.proxy.minecraft.world.level.chunk.ChunkAccessProxy;
import net.momirealms.sparrow.nbt.ListTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class BukkitCEChunk extends CEChunk {

    public BukkitCEChunk(CEWorld world, ChunkPos chunkPos) {
        super(world, chunkPos);
    }

    public BukkitCEChunk(CEWorld world, ChunkPos chunkPos, CESection[] sections, @Nullable ListTag blockEntitiesTag, @Nullable ListTag blockEntityRenders) {
        super(world, chunkPos, sections, blockEntitiesTag, blockEntityRenders);
    }

    @Override
    public void setSection(@NotNull CESection section) {
        Chunk access = super.chunkAccess;
        if (access == null) {
            super.setSection(section);
            return;
        }
        Object[] sections = ChunkAccessProxy.INSTANCE.getSections(access.minecraftChunk());
        synchronized (sections) {
            this.replaceSection(sections, section);
            this.setUnsaved(true);
        }
    }

    @Override
    protected void replaceSections(CESection[] sections) {
        Chunk access = super.chunkAccess;
        if (access == null) {
            super.replaceSections(sections);
            return;
        }
        Object[] minecraftSections = ChunkAccessProxy.INSTANCE.getSections(access.minecraftChunk());
        synchronized (minecraftSections) {
            try {
                for (CESection section : sections) {
                    this.replaceSection(minecraftSections, section);
                }
            } finally {
                this.setUnsaved(true);
            }
        }
    }

    private void replaceSection(Object[] minecraftSections, CESection section) {
        int index = this.sectionIndex(section.sectionY);
        InjectedStorage holder = WorldStorageInjector.getInjectedStorage(minecraftSections[index]);
        if (holder != null && holder.chunk() == this) {
            holder.setSection(section);
        }
        super.sections[index] = section;
    }
}
