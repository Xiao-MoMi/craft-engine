package net.momirealms.craftengine.bukkit.entity.furniture.behavior;

import it.unimi.dsi.fastutil.ints.IntLinkedOpenHashSet;
import net.momirealms.craftengine.bukkit.entity.seat.BukkitSeat;
import net.momirealms.craftengine.bukkit.util.BukkitItemUtils;
import net.momirealms.craftengine.bukkit.util.LevelUtils;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.FurnitureDefinition;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorFactory;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorTemplate;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.entity.seat.SeatConfig;
import net.momirealms.craftengine.core.entity.seat.SeatOwner;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.sparrow.nbt.CompoundTag;
import org.bukkit.entity.Entity;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public final class SeatFurnitureBehaviorTemplate extends FurnitureBehaviorTemplate {
    public static final FurnitureBehaviorFactory<SeatFurnitureBehaviorTemplate> FACTORY = (furniture, section) -> new SeatFurnitureBehaviorTemplate(furniture, section.getList("seats", SeatConfig::fromConfig));
    private final Map<String, Layout> layouts = new HashMap<>();
    private final Layout fallback;

    private SeatFurnitureBehaviorTemplate(FurnitureDefinition furniture, List<SeatConfig> shared) {
        super(furniture);
        this.fallback = Layout.compile(List.of(), shared);
    }

    public static void merge(FurnitureDefinition furniture, List<FurnitureBehaviorTemplate> behaviors, Map<String, List<List<SeatConfig>>> variantSeats) {
        SeatFurnitureBehaviorTemplate template = null;
        List<SeatConfig> merged = null;
        for (Iterator<FurnitureBehaviorTemplate> iterator = behaviors.iterator(); iterator.hasNext();) {
            if (iterator.next() instanceof SeatFurnitureBehaviorTemplate seat) {
                iterator.remove();
                if (template == null) {
                    template = seat;
                } else {
                    if (merged == null) {
                        merged = new ArrayList<>(Arrays.asList(template.fallback.configs));
                    }
                    Collections.addAll(merged, seat.fallback.configs);
                }
            }
        }
        if (merged != null) {
            template = new SeatFurnitureBehaviorTemplate(furniture, merged);
        }
        if (variantSeats.isEmpty() && (template == null || template.fallback.configs.length == 0)) {
            return;
        }
        if (template == null) {
            template = new SeatFurnitureBehaviorTemplate(furniture, List.of());
        }
        List<SeatConfig> shared = Arrays.asList(template.fallback.configs);
        for (Map.Entry<String, List<List<SeatConfig>>> entry : variantSeats.entrySet()) {
            template.layouts.put(entry.getKey(), Layout.compile(entry.getValue(), shared));
        }
        behaviors.add(template);
    }

    @Override
    public SeatController createController(Furniture furniture) {
        return new SeatController(furniture);
    }

    record Layout(SeatConfig[] configs, int[][] local, int[] shared) {
        static Layout compile(List<List<SeatConfig>> groups, List<SeatConfig> shared) {
            // Assign one slot per position in hitbox order, keeping the first rotation settings.
            Map<Vector3f, Integer> slots = new HashMap<>();
            List<SeatConfig> configs = new ArrayList<>();
            int[][] local = new int[groups.size()][];
            for (int i = 0; i < groups.size(); i++) {
                List<SeatConfig> group = groups.get(i);
                if (!group.isEmpty()) {
                    local[i] = indices(group, slots, configs);
                }
            }
            int[] common = indices(shared, slots, configs);
            for (int i = 0; i < local.length; i++) {
                if (local[i] != null && common.length > 0) {
                    IntLinkedOpenHashSet merged = new IntLinkedOpenHashSet(local[i]);
                    for (int slot : common) {
                        merged.add(slot);
                    }
                    local[i] = merged.toIntArray();
                }
            }
            return new Layout(configs.toArray(SeatConfig[]::new), local, common);
        }

        private static int[] indices(List<SeatConfig> group, Map<Vector3f, Integer> slots, List<SeatConfig> configs) {
            IntLinkedOpenHashSet indices = new IntLinkedOpenHashSet(group.size());
            for (SeatConfig config : group) {
                Integer slot = slots.putIfAbsent(config.position(), configs.size());
                if (slot == null) {
                    slot = configs.size();
                    configs.add(config);
                }
                indices.add(slot.intValue());
            }
            return indices.toIntArray();
        }

        int[] candidates(int index) {
            return index >= 0 && index < this.local.length && this.local[index] != null ? this.local[index] : this.shared;
        }
    }

    public final class SeatController extends FurnitureController implements SeatOwner {
        private Layout layout;
        private List<BukkitSeat<SeatController>> seats = List.of();

        private SeatController(Furniture furniture) {
            super(furniture);
        }

        @Override
        public void onVariantLoad() {
            SeatFurnitureBehaviorTemplate template = SeatFurnitureBehaviorTemplate.this;
            this.layout = template.layouts.getOrDefault(super.furniture.currentVariant().name(), template.fallback);
        }

        @Override
        public InteractionResult useOnFurniture(FurnitureHitBox hitBox, InteractEntityContext context) {
            Player player = context.getPlayer();
            if (this.layout == null || context.isSecondaryUseActive() || player.hasInteractionInThisTick()) {
                return InteractionResult.TRY_EMPTY_HAND;
            }
            if (BukkitItemUtils.isDebugStick(context.getHand() == InteractionHand.MAIN_HAND ? context.getItem() : player.getItemInHand(InteractionHand.MAIN_HAND))) {
                return InteractionResult.TRY_EMPTY_HAND;
            }
            int index = this.layout.local.length == 0 ? -1 : super.furniture.hitboxes().indexOf(hitBox);
            int[] candidates = this.layout.candidates(index);
            if (candidates.length == 0) {
                return InteractionResult.TRY_EMPTY_HAND;
            }
            if (this.seats.isEmpty()) {
                this.seats = new ArrayList<>(this.layout.configs.length);
                for (SeatConfig config : this.layout.configs) {
                    this.seats.add(new BukkitSeat<>(this, config));
                }
            }
            for (int slot : candidates) {
                BukkitSeat<SeatController> seat = this.seats.get(slot);
                if (!seat.isOccupied() && seat.spawnSeat(player, super.furniture.position())) {
                    return InteractionResult.SUCCESS;
                }
            }
            return InteractionResult.TRY_EMPTY_HAND;
        }

        @Override
        public void onVariantUnload() {
            this.layout = null;
            List<BukkitSeat<SeatController>> seats = this.seats;
            this.seats = List.of();
            for (BukkitSeat<SeatController> seat : seats) {
                Entity seatEntity = seat.getSeatEntity();
                if (seatEntity == null || !seatEntity.isValid()) {
                    continue;
                }
                if (VersionHelper.hasPaperPatch && !LevelUtils.canRemoveEntity(CraftEntityProxy.INSTANCE.getEntity(seatEntity))) {
                    continue;
                }
                seat.destroy();
            }
        }

        @Override
        public void saveSeatEntityData(CompoundTag data) {
            data.putString("type", "furniture");
            data.putInt("entity_id", super.furniture.entityId());
        }
    }
}
