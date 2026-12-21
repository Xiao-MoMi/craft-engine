package net.momirealms.craftengine.bukkit.compatibility.worldedit;

import com.fastasyncworldedit.core.queue.Filter;
import com.fastasyncworldedit.core.queue.IBatchProcessor;
import com.sk89q.worldedit.extent.AbstractDelegateExtent;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.extent.MaskingExtent;
import com.sk89q.worldedit.function.mask.BlockMask;
import com.sk89q.worldedit.function.mask.ExistingBlockMask;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.function.pattern.Pattern;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

final class FaweBatchExtent extends AbstractDelegateExtent {

    FaweBatchExtent(Extent extent) {
        super(extent);
    }

    @Override
    public Extent addProcessor(IBatchProcessor processor) {
        if (!(processor instanceof MaskingExtent masking)) {
            return super.addProcessor(processor);
        }
        // 逐块记录历史时必须先检查掩码。FAWE 的 MaskingExtent 只检查向量重载。
        super.extent = new MaskingExtent(super.extent, masking.getMask()) {
            @Override
            public <B extends BlockStateHolder<B>> boolean setBlock(int x, int y, int z, B block) {
                return this.getMask().test(BlockVector3.at(x, y, z)) && this.getExtent().setBlock(x, y, z, block);
            }
        };
        return this;
    }

    @Override
    public <B extends BlockStateHolder<B>> boolean setBlock(BlockVector3 pos, B block) {
        // FAWE 的区域限制只拦截整数坐标重载。
        return this.setBlock(pos.x(), pos.y(), pos.z(), block);
    }

    @Override
    public int setBlocks(Set<BlockVector3> positions, Pattern pattern) {
        return this.fill(positions, null, pattern);
    }

    @Override
    public int setBlocks(Region region, Pattern pattern) {
        return this.fill(region, null, pattern);
    }

    @Override
    public <B extends BlockStateHolder<B>> int setBlocks(Region region, B block) {
        return this.fill(region, null, block);
    }

    @Override
    public int replaceBlocks(Region region, Mask mask, Pattern pattern) {
        return this.fill(region, mask, pattern);
    }

    @Override
    public int replaceBlocks(Region region, Set<BaseBlock> filter, Pattern pattern) {
        return this.fill(region, filter == null ? new ExistingBlockMask(this) : new BlockMask(this, filter), pattern);
    }

    @Override
    public <B extends BlockStateHolder<B>> int replaceBlocks(Region region, Set<BaseBlock> filter, B block) {
        return this.replaceBlocks(region, filter, (Pattern) block);
    }

    private int fill(Iterable<BlockVector3> positions, @Nullable Mask mask, Pattern pattern) {
        int count = 0;
        // BaseBlock.apply 总是返回 true，固定方块需要按实际写入结果计数。
        if (pattern instanceof BaseBlock block) {
            for (BlockVector3 pos : positions) {
                if ((mask == null || mask.test(pos)) && this.setBlock(pos, block)) {
                    count++;
                }
            }
            return count;
        }
        for (BlockVector3 pos : positions) {
            if ((mask == null || mask.test(pos)) && pattern.apply(this, pos, pos)) {
                count++;
            }
        }
        return count;
    }

    @Override
    public <T extends Filter> T apply(Region region, T filter, boolean full) {
        return this.apply((Iterable<BlockVector3>) region, filter);
    }
}
