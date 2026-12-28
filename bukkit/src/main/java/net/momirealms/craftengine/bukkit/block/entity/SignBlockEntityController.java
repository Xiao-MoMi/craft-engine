package net.momirealms.craftengine.bukkit.block.entity;

import net.momirealms.craftengine.bukkit.block.behavior.SignBlockBehavior;
import net.momirealms.craftengine.bukkit.block.entity.renderer.dynamic.DynamicSignBlockEntityElement;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.ListTag;
import net.momirealms.sparrow.nbt.StringTag;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.function.Consumer;

public final class SignBlockEntityController extends BlockEntityController {
    private static final String DATA_KEY = "craftengine:sign";
    private static final String[] EMPTY_LINES = {"", "", "", ""};
    public final SignBlockBehavior behavior;
    private final DynamicSignBlockEntityElement frontElement;
    private final DynamicSignBlockEntityElement backElement;
    private String[] frontLines = EMPTY_LINES;
    private String[] backLines = EMPTY_LINES;
    volatile @Nullable SignEditor editor;

    public SignBlockEntityController(BlockEntity blockEntity, SignBlockBehavior behavior) {
        super(blockEntity);
        this.behavior = behavior;
        this.frontElement = new DynamicSignBlockEntityElement(blockEntity.pos, true);
        this.backElement = new DynamicSignBlockEntityElement(blockEntity.pos, false);
    }

    @Override
    public boolean hasElement() {
        return true;
    }

    @Override
    public void gatherElements(Consumer<BlockEntityElement> consumer) {
        consumer.accept(this.frontElement);
        consumer.accept(this.backElement);
    }

    public String[] lines(boolean front) {
        return (front ? this.frontLines : this.backLines).clone();
    }

    public void setLines(boolean front, String[] lines) {
        if (lines.length != EMPTY_LINES.length) {
            throw new IllegalArgumentException("A sign must have four lines per side");
        }
        if (Arrays.equals(front ? this.frontLines : this.backLines, lines)) {
            return;
        }
        String[] updated = Arrays.equals(lines, EMPTY_LINES) ? EMPTY_LINES : lines.clone();
        if (front) {
            this.frontLines = updated;
        } else {
            this.backLines = updated;
        }
        this.refresh(front ? this.frontElement : this.backElement, updated, this.behavior.yaw(super.blockEntity.blockState));
        super.blockEntity.world.blockEntityChanged(super.blockEntity.pos);
    }

    @Override
    public void preBlockStateChange(ImmutableBlockState newState) {
        float yaw = this.behavior.yaw(newState);
        if (yaw != this.behavior.yaw(super.blockEntity.blockState)) {
            this.refresh(this.frontElement, this.frontLines, yaw);
            this.refresh(this.backElement, this.backLines, yaw);
        }
    }

    private void refresh(DynamicSignBlockEntityElement element, String[] lines, float yaw) {
        boolean hadText = element.hasText();
        if (!hadText && lines == EMPTY_LINES) {
            return;
        }
        element.setText(this.behavior, lines == EMPTY_LINES ? null : String.join("\n", lines), yaw);
        if (super.blockEntity.world == null) {
            return;
        }
        CEChunk chunk = super.blockEntity.world.getChunkAtIfLoaded(super.blockEntity.pos);
        if (chunk == null) {
            return;
        }
        for (Player player : chunk.getTrackedBy()) {
            if (!player.isDynamicBlockEntityVisible(super.blockEntity.pos)) {
                continue;
            }
            if (lines == EMPTY_LINES) {
                element.hide(player);
            } else if (hadText) {
                element.update(player);
            } else {
                element.show(player);
            }
        }
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        CompoundTag data = tag.getCompound(DATA_KEY);
        this.frontLines = data == null ? EMPTY_LINES : readLines(data.getList("front"));
        this.backLines = data == null ? EMPTY_LINES : readLines(data.getList("back"));
        float yaw = this.behavior.yaw(super.blockEntity.blockState);
        this.refresh(this.frontElement, this.frontLines, yaw);
        this.refresh(this.backElement, this.backLines, yaw);
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        if (this.frontLines == EMPTY_LINES && this.backLines == EMPTY_LINES) {
            return;
        }
        CompoundTag data = new CompoundTag();
        writeLines(data, "front", this.frontLines);
        writeLines(data, "back", this.backLines);
        tag.put(DATA_KEY, data);
    }

    private static String[] readLines(@Nullable ListTag list) {
        if (list == null) {
            return EMPTY_LINES;
        }
        String[] lines = EMPTY_LINES.clone();
        int count = Math.min(list.size(), lines.length);
        for (int i = 0; i < count; i++) {
            lines[i] = list.getString(i, "");
        }
        return Arrays.equals(lines, EMPTY_LINES) ? EMPTY_LINES : lines;
    }

    private static void writeLines(CompoundTag data, String key, String[] lines) {
        if (lines != EMPTY_LINES) {
            ListTag list = new ListTag();
            for (String line : lines) {
                list.add(new StringTag(line));
            }
            data.put(key, list);
        }
    }

    @Override
    public void onUnload() {
        SignEditor.close(this);
    }

    @Override
    public void onRemove() {
        SignEditor.close(this);
    }
}
