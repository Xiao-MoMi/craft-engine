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
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

public final class SignBlockEntityController extends BlockEntityController {
    public final SignBlockBehavior behavior;
    private final DynamicSignBlockEntityElement frontElement;
    private final DynamicSignBlockEntityElement backElement;
    private SignText frontText = SignText.EMPTY;
    private SignText backText = SignText.EMPTY;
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
        return this.text(front).lines();
    }

    private SignText text(boolean front) {
        return front ? this.frontText : this.backText;
    }

    public void setLines(boolean front, String[] lines) {
        SignText current = this.text(front);
        SignText updated = current.withMessages(lines);
        if (updated == current) {
            return;
        }
        if (front) {
            this.frontText = updated;
        } else {
            this.backText = updated;
        }
        this.refresh(front ? this.frontElement : this.backElement, updated, this.behavior.yaw(super.blockEntity.blockState));
        super.blockEntity.world.blockEntityChanged(super.blockEntity.pos);
    }

    @Override
    public void preBlockStateChange(ImmutableBlockState newState) {
        float yaw = this.behavior.yaw(newState);
        if (yaw != this.behavior.yaw(super.blockEntity.blockState)) {
            this.refresh(this.frontElement, this.frontText, yaw);
            this.refresh(this.backElement, this.backText, yaw);
        }
    }

    private void refresh(DynamicSignBlockEntityElement element, SignText text, float yaw) {
        boolean hadText = element.hasText();
        if (!hadText && text.isEmpty()) {
            return;
        }
        element.setText(this.behavior, text.isEmpty() ? null : text.displayText(), yaw);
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
            if (text.isEmpty()) {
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
        this.frontText = SignText.load(tag.getCompound("front_text"));
        this.backText = SignText.load(tag.getCompound("back_text"));
        float yaw = this.behavior.yaw(super.blockEntity.blockState);
        this.refresh(this.frontElement, this.frontText, yaw);
        this.refresh(this.backElement, this.backText, yaw);
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        tag.put("front_text", this.frontText.save());
        tag.put("back_text", this.backText.save());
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
