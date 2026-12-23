package net.momirealms.craftengine.bedrock.geyser.entity.display.model;

import net.momirealms.craftengine.bedrock.BedrockDisplayStyle;
import net.momirealms.craftengine.bedrock.BedrockHeldItemType;
import net.momirealms.craftengine.bedrock.geyser.entity.display.DisplayPose;
import net.momirealms.craftengine.bedrock.geyser.entity.display.model.GeyserModelDisplayManager.Appearance;
import net.momirealms.craftengine.bedrock.geyser.entity.display.model.GeyserModelDisplayManager.Model;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserItemRuntime;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserItemTints;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserPlayerHeads;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.proxy.registry.type.ItemMappingsProxy;
import org.cloudburstmc.math.GenericMath;
import org.cloudburstmc.math.imaginary.Quaternionf;
import org.cloudburstmc.math.vector.Vector2f;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityDataTypes;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityFlag;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityLinkData;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.cloudburstmc.protocol.bedrock.packet.*;
import org.geysermc.geyser.api.block.custom.CustomBlockState;
import org.geysermc.geyser.entity.spawn.EntitySpawnContext;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.entity.type.Tickable;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.geyser.item.Items;
import org.geysermc.geyser.level.block.type.BlockState;
import org.geysermc.geyser.registry.BlockRegistries;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.registry.type.ItemMapping;
import org.geysermc.geyser.translator.item.ItemTranslator;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.ResolvableProfile;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

import static net.momirealms.craftengine.bedrock.geyser.entity.display.model.GeyserModelDisplayManager.DEFAULT_DISPLAY_CONTEXT;

public final class GeyserModelDisplayEntity extends Entity implements Tickable {
    private static final int NO_HEAD_MODEL = -1;
    private final GeyserModelDisplayManager displays;
    private final GeyserHeldItemTypes heldItemTypes;
    private final ModelDisplayInterpolation interpolation = new ModelDisplayInterpolation();

    private ModelDisplayProperties carrier;
    private Model model;
    private String itemIdentifier;
    private GeyserItemStack displayItem;
    private int headSkin = NO_HEAD_MODEL;
    private ResolvableProfile headProfile;
    private GeyserDisplayHead head;
    private ItemData equipment = ItemData.AIR;
    private BedrockHeldItemType heldItemType = BedrockHeldItemType.NATIVE;
    private int displayContext;
    private int billboard;
    private boolean hidden;
    private boolean renderingSuspended;
    private double viewDistanceSquared = 64d * 64d;
    private Vector3f lastViewerPosition;
    private Vector3f lastDisplayPosition;
    private boolean appearanceDirty = true;
    private boolean orientationDirty;

    private DisplayPose sentPose;
    private Appearance sentAppearance;
    private int sentShape;
    private ItemData sentEquipment = ItemData.AIR;
    private int sentDyeColor = -1;
    private int sentStyle;
    private float sentYaw;
    private float sentPitch;

    private int teleportDuration;
    private int movementTicks;
    private Vector3f renderPosition;
    private float renderYaw;
    private float renderPitch;
    private Vector3f seatOffset;

    GeyserModelDisplayEntity(EntitySpawnContext context, GeyserModelDisplayManager displays, ModelDisplayProperties carrier) {
        super(context);
        this.displays = displays;
        this.heldItemTypes = displays.heldItemTypes(this.session.protocolVersion());
        this.carrier = carrier;
        this.renderPosition = this.position;
        this.renderYaw = this.yaw;
        this.renderPitch = this.pitch;
    }

    @Override
    protected void initializeMetadata() {
        super.initializeMetadata();
        this.setFlag(EntityFlag.HAS_GRAVITY, false);
        this.setFlag(EntityFlag.HAS_COLLISION, false);
    }

    void item(ItemStack stack) {
        this.appearanceDirty = true;
        this.displayItem = GeyserItemStack.from(this.session, stack);
        this.clearHeldEquipment();
        this.headSkin = NO_HEAD_MODEL;
        if (stack != null && stack.getId() == Items.PLAYER_HEAD.javaId() && stack.getAmount() > 0 && this.tryHeadModel()) {
            this.headProfile(null);
            return;
        }
        ItemData translated = stack == null || stack.getAmount() <= 0 ? ItemData.AIR : ItemTranslator.translateToBedrock(this.session, stack);
        this.itemIdentifier = translated.getDefinition().getIdentifier();
        this.model = this.displays.resolve(this.itemIdentifier, this.session, this.entityId);
        ResolvableProfile profile = null;
        if (this.model == null && translated != ItemData.AIR) {
            profile = this.vanillaItem(stack, translated);
        }
        this.headProfile(profile);
    }

    private boolean tryHeadModel() {
        GeyserPlayer player = this.displays.headViewer(this.session);
        if (player == null || !player.clientPackLoaded()) {
            return false;
        }
        GeyserItemRuntime items = player.items();
        String id = items == null ? null : items.displayHeadModel(this.displayItem);
        if (id == null) {
            return false;
        }
        Model model = this.displays.resolve(id, this.session, this.entityId);
        if (model == null) {
            return false;
        }
        this.itemIdentifier = id;
        this.model = model;
        // 皮肤 0 是同一载体内的 Steve。换肤只改属性，不打断插值和骑乘关系。
        if (player.headModelsLoaded()) {
            this.headSkin = items.displayHeadSkin(player, id, this.displayItem);
        }
        return true;
    }

    @Nullable
    private ResolvableProfile vanillaItem(ItemStack stack, ItemData translated) {
        String identifier = this.itemIdentifier;
        boolean head = GeyserPlayerHeads.isHead(identifier);
        if (!head && !identifier.startsWith("minecraft:")) {
            return null;
        }
        ItemMapping mapping = this.session.getItemMappings().getMapping(stack);
        this.model = this.displays.vanilla(mapping);
        if (this.model == null || this.model.appearance(DEFAULT_DISPLAY_CONTEXT).shape() != 0) {
            return null;
        }
        this.setHeldEquipment(translated, mapping);
        return head && mapping.getJavaItem() == Items.PLAYER_HEAD ? this.displayItem.getComponent(DataComponentTypes.PROFILE) : null;
    }

    private void headProfile(@Nullable ResolvableProfile profile) {
        if (!GeyserDisplayHead.sameProfile(this.headProfile, profile)) {
            this.removeHead();
            this.headProfile = profile;
        }
    }

    void refreshModel() {
        if (this.itemIdentifier == null) {
            return;
        }
        Model model = this.displays.resolve(this.itemIdentifier, this.session, this.entityId);
        if (model == this.model) {
            return;
        }
        if (model == null) {
            this.item(this.displayItem.getItemStack());
        } else {
            this.model = model;
            this.appearanceDirty = true;
            this.clearHeldEquipment();
            this.headProfile(null);
        }
        this.updateBedrockMetadata();
    }

    void context(byte value) {
        if (this.displayContext != value) {
            this.displayContext = value;
            this.appearanceDirty = true;
        }
    }

    void block(int stateId) {
        this.headProfile(null);
        this.itemIdentifier = null;
        this.appearanceDirty = true;
        this.displayContext = DEFAULT_DISPLAY_CONTEXT;
        this.displayItem = null;
        this.clearHeldEquipment();
        BlockState state = BlockState.of(stateId);
        this.model = this.displays.block(state);
        if (this.model != null) {
            return;
        }
        CustomBlockState custom = BlockRegistries.CUSTOM_BLOCK_STATE_OVERRIDES.get(stateId);
        if (custom != null) {
            Map<?, ?> items = (Map<?, ?>) ItemMappingsProxy.INSTANCE.customBlockItemDefinitions(this.session.getItemMappings());
            ItemDefinition definition = (ItemDefinition) items.get(custom.block());
            if (definition != null) {
                this.equipment = ItemData.builder().definition(definition).blockDefinition(this.session.getBlockMappings().getBedrockBlock(stateId)).count(1).build();
                this.heldItemType = BedrockHeldItemType.BLOCK;
                this.model = this.displays.heldBlock();
                return;
            }
        }
        int itemId = state.block().asItem().javaId();
        if (itemId == 0) {
            return;
        }
        ItemStack stack = GeyserItemStack.of(this.session, itemId, 1).getItemStack();
        ItemData translated = ItemTranslator.translateToBedrock(this.session, stack);
        this.setHeldEquipment(translated, this.session.getItemMappings().getMapping(stack));
        this.model = this.displays.heldBlock();
    }

    private void clearHeldEquipment() {
        this.equipment = ItemData.AIR;
        this.heldItemType = BedrockHeldItemType.NATIVE;
    }

    private void setHeldEquipment(ItemData equipment, ItemMapping mapping) {
        this.equipment = equipment;
        this.heldItemType = this.heldItemTypes.resolve(equipment.getDefinition(), mapping.isBlock());
    }

    void billboard(byte value) {
        int mode = value >= 0 && value <= 3 ? value : 0;
        if (this.billboard != mode) {
            this.billboard = mode;
            this.orientationDirty = true;
        }
    }

    void viewRange(float value) {
        double distance = Math.max(0, value) * 64d;
        if (this.viewDistanceSquared != distance * distance) {
            this.viewDistanceSquared = distance * distance;
            this.lastViewerPosition = null;
        }
    }

    private void updateVisibility() {
        Vector3f viewer = this.session.getPlayerEntity().getPosition();
        Vector3f display = this.renderPosition;
        if (this.vehicle != null) {
            Entity root = this.vehicle;
            while (root.getVehicle() != null) {
                root = root.getVehicle();
            }
            display = root.getPosition();
        }
        if (viewer == this.lastViewerPosition && display == this.lastDisplayPosition) {
            return;
        }
        this.lastViewerPosition = viewer;
        this.lastDisplayPosition = display;
        double dx = (double) display.getX() - viewer.getX();
        double dy = (double) display.getY() - viewer.getY();
        double dz = (double) display.getZ() - viewer.getZ();
        boolean hidden = dx * dx + dy * dy + dz * dz >= this.viewDistanceSquared;
        if (this.hidden != hidden) {
            this.hidden = hidden;
            this.orientationDirty = true;
        }
    }

    void startInterpolation(int delay) {
        this.interpolation.start(delay);
    }

    void duration(int ticks) {
        this.interpolation.duration(ticks);
    }

    void translation(Vector3f value) {
        this.interpolation.translation(value);
    }

    void scale(Vector3f value) {
        this.interpolation.scale(value);
    }

    void left(Quaternionf value) {
        this.interpolation.left(value);
    }

    void right(Quaternionf value) {
        this.interpolation.right(value);
    }

    void teleportDuration(int ticks) {
        this.teleportDuration = Math.clamp(ticks, 0, 59);
    }

    @Override
    public void updateBedrockMetadata() {
        this.updateDisplay(false);
        super.updateBedrockMetadata();
        this.updateHead(false);
    }

    private void updateDisplay(boolean spawning) {
        this.updateVisibility();
        if (!spawning && this.hidden) {
            if (!this.renderingSuspended) {
                this.renderingSuspended = true;
                this.removeHead();
                int style = this.sentStyle | BedrockDisplayStyle.HIDDEN_FLAG;
                this.updatePropertiesBatched(batch -> this.carrier.style(batch, style), false);
                this.sentStyle = style;
                this.updateEquipment();
            }
            return;
        }
        boolean resuming = this.renderingSuspended;
        this.renderingSuspended = this.hidden;
        boolean appearanceDirty = this.appearanceDirty;
        if (!spawning && !resuming && !appearanceDirty && !this.orientationDirty && !this.interpolation.dirty()) {
            return;
        }
        this.appearanceDirty = false;
        this.orientationDirty = false;
        Appearance appearance;
        int dyeColor;
        if (!appearanceDirty) {
            appearance = this.sentAppearance;
            dyeColor = this.sentDyeColor;
        } else if (this.model == null) {
            appearance = Appearance.EMPTY;
            dyeColor = -1;
        } else {
            appearance = this.model.appearance(this.displayContext);
            dyeColor = GeyserItemTints.color(this.displayItem, appearance.tintSource());
        }

        boolean skinned = this.headSkin != NO_HEAD_MODEL && appearance.headShape() != 0;
        int shape = skinned ? appearance.headShape() : appearance.shape();
        boolean carrierChanged = appearanceDirty && this.updateCarrierDefinition(skinned, appearance.shape());
        DisplayPose pose = this.interpolation.target();
        boolean fullUpdate = spawning || resuming || carrierChanged || this.sentPose == null;
        boolean appearanceChanged = fullUpdate || appearance != this.sentAppearance || shape != this.sentShape;
        boolean dyeChanged = fullUpdate || dyeColor != this.sentDyeColor;
        boolean interpolationChanged = fullUpdate || this.interpolation.dirty();
        boolean yawChanged = fullUpdate || this.renderYaw != this.sentYaw;
        boolean pitchChanged = fullUpdate || this.renderPitch != this.sentPitch;
        int style = BedrockDisplayStyle.pack(this.billboard, this.hidden, skinned ? this.headSkin : this.heldItemType.id());
        boolean styleChanged = fullUpdate || style != this.sentStyle;
        if (!spawning && !carrierChanged && (appearanceDirty || styleChanged)) {
            this.updateEquipment();
        }
        if (!appearanceChanged && !dyeChanged && !interpolationChanged && !yawChanged && !pitchChanged && !styleChanged) {
            return;
        }

        DisplayPose previousPose = fullUpdate ? null : this.sentPose;
        Appearance previousAppearance = fullUpdate ? null : this.sentAppearance;
        int previousShape = this.sentShape;
        if (interpolationChanged && this.head != null) {
            this.interpolation.applyTo(this.head.transform, fullUpdate);
        }
        boolean durationChanged = fullUpdate || this.interpolation.durationChanged();
        boolean delayChanged = fullUpdate || this.interpolation.delayChanged();
        int interpolationSequence = interpolationChanged ? this.interpolation.consume(!this.valid || fullUpdate) : -1;
        this.updatePropertiesBatched(batch -> {
            if (appearanceChanged) {
                this.carrier.model(batch, shape, appearance, previousShape, previousAppearance);
            }
            if (interpolationChanged) {
                this.carrier.interpolation(batch, interpolationSequence, this.interpolation, durationChanged, delayChanged);
            }
            if (dyeChanged) {
                this.carrier.dye(batch, dyeColor);
            }
            if (pose != previousPose) {
                this.carrier.pose(batch, pose, previousPose);
            }
            if (yawChanged || pitchChanged) {
                this.carrier.orientation(batch, this.renderYaw, this.renderPitch, yawChanged, pitchChanged);
            }
            if (styleChanged) {
                this.carrier.style(batch, style);
            }
        }, false);
        this.sentPose = pose;
        this.sentAppearance = appearance;
        this.sentShape = shape;
        this.sentStyle = style;
        this.sentDyeColor = dyeColor;
        this.sentYaw = this.renderYaw;
        this.sentPitch = this.renderPitch;
        if (carrierChanged && this.valid && !spawning) {
            this.respawnCarrier();
        }
    }

    private boolean updateCarrierDefinition(boolean skinned, int shape) {
        if (this.model == null) {
            return false;
        }
        ModelDisplayProperties target = skinned ? this.displays.headCarrier() : this.displays.modelCarrier(this.model, shape);
        if (this.carrier == target) {
            return false;
        }
        this.carrier = target;
        this.bedrockDefinition = Registries.BEDROCK_ENTITY_DEFINITIONS.get(this.carrier.id());
        return true;
    }

    @Override
    public void spawnEntity() {
        this.updateDisplay(true);
        this.spawnCarrier();
        this.updateHead(true);
    }

    @Override
    public void despawnEntity() {
        this.removeHead();
        super.despawnEntity();
    }

    private void removeHead() {
        if (this.head != null) {
            this.head.despawnEntity();
            this.head = null;
        }
    }

    private void updateHead(boolean teleported) {
        if (this.headProfile == null || this.hidden || !this.valid) {
            return;
        }
        Vector3f base = this.renderPosition;
        if (this.vehicle != null) {
            base = this.vehicle.bedrockPosition();
            if (this.seatOffset != null) {
                base = base.add(Quaternionf.fromAngleDegAxis(-this.vehicle.getYaw(), Vector3f.UNIT_Y).rotate(this.seatOffset));
            }
        }
        if (this.head == null) {
            this.head = new GeyserDisplayHead(this.session, this.sentPose);
            this.head.spawn(base, this.headProfile, this::updateEquipment);
            teleported = true;
        }
        float yaw = this.renderYaw;
        float pitch = this.renderPitch;
        if (this.billboard != 0) {
            Vector2f camera = this.displays.cameraAngles(this.session);
            if (this.billboard != 2) {
                yaw = (camera == null ? this.session.getPlayerEntity().getYaw() : camera.getX()) + 180;
            }
            if (this.billboard != 1) {
                pitch = -(camera == null ? this.session.getPlayerEntity().getPitch() : camera.getY());
            }
        }
        this.head.place(base, this.sentAppearance, yaw, pitch, teleported);
    }

    private void spawnCarrier() {
        super.spawnEntity();
        this.sentEquipment = ItemData.AIR;
        this.updateEquipment();
    }

    private void respawnCarrier() {
        // 复用运行时 ID，先生成新载体并发送装备，再恢复原有骑乘关系
        RemoveEntityPacket remove = new RemoveEntityPacket();
        remove.setUniqueEntityId(this.geyserId);
        this.session.sendUpstreamPacket(remove);
        this.spawnCarrier();
        if (this.vehicle != null) {
            this.sendPassengerLink(this.vehicle, this);
        }
        for (Entity passenger : this.passengers) {
            this.sendPassengerLink(this, passenger);
        }
    }

    private void updateEquipment() {
        ItemData visibleEquipment = this.hidden || (this.head != null && this.head.showing()) ? ItemData.AIR : this.equipment;
        if (!this.valid || visibleEquipment == this.sentEquipment || visibleEquipment.equals(this.sentEquipment)) {
            return;
        }
        this.sentEquipment = visibleEquipment;
        MobEquipmentPacket packet = new MobEquipmentPacket();
        packet.setRuntimeEntityId(this.geyserId);
        packet.setItem(visibleEquipment);
        packet.setInventorySlot(0);
        packet.setHotbarSlot(-1);
        packet.setContainerId(0);
        this.session.sendUpstreamPacket(packet);
    }

    private void sendPassengerLink(Entity vehicle, Entity passenger) {
        EntityLinkData.Type type = vehicle.getPassengers().indexOf(passenger) <= 0 ? EntityLinkData.Type.RIDER : EntityLinkData.Type.PASSENGER;
        SetEntityLinkPacket link = new SetEntityLinkPacket();
        link.setEntityLink(new EntityLinkData(
                vehicle.geyserId(),
                passenger.geyserId(),
                type,
                true,
                false,
                0
        ));
        this.session.sendUpstreamPacket(link);
    }

    @Override
    public void tick() {
        if (this.head != null) {
            this.head.transform.tick();
        }
        int ticks = this.movementTicks;
        if (ticks > 0) {
            this.movementTicks = ticks - 1;
            this.sampleMovement(ticks);
        }
        this.updateDisplay(false);
        this.updateHead(false);
    }

    private void sampleMovement(int ticks) {
        double step = 1.0 / ticks;
        if (!this.renderPosition.equals(this.position)) {
            Vector3f from = this.renderPosition;
            Vector3f to = this.position;
            this.renderPosition = ticks == 1 ? to : Vector3f.from(
                    from.getX() + (to.getX() - (double) from.getX()) * step,
                    from.getY() + (to.getY() - (double) from.getY()) * step,
                    from.getZ() + (to.getZ() - (double) from.getZ()) * step
            );
            if (!this.renderPosition.equals(from)) {
                this.sendMovement(false);
            }
        }
        float yaw = (float) (this.renderYaw + GenericMath.wrapAngleDeg(this.yaw - this.renderYaw) * step);
        float pitch = (float) (this.renderPitch + (this.pitch - (double) this.renderPitch) * step);
        this.renderRotation(yaw, pitch);
    }

    @Override
    public void moveRelativeRaw(
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            float headYaw,
            boolean grounded
    ) {
        Vector3f target = x == 0 && y == 0 && z == 0 ? this.position : this.position.add(x, y, z);
        this.moveAbsoluteRaw(
                target,
                yaw,
                pitch,
                headYaw,
                grounded,
                false
        );
    }

    @Override
    public void moveAbsoluteRaw(
            Vector3f position,
            float yaw,
            float pitch,
            float headYaw,
            boolean grounded,
            boolean teleported
    ) {
        boolean groundChanged = this.onGround != grounded;
        this.setOnGround(grounded);
        // Geyser 用上一包的目标解码相对坐标和缺省朝向，基岩只接收插值后的显示值
        boolean changed = !position.equals(this.position) || yaw != this.yaw || pitch != this.pitch;
        this.setPosition(position);
        this.setYaw(yaw);
        this.setPitch(pitch);
        this.setHeadYaw(yaw);
        if (teleported || this.teleportDuration == 0) {
            this.movementTicks = 0;
            boolean positionChanged = !position.equals(this.renderPosition);
            this.renderPosition = position;
            this.renderRotation(yaw, pitch);
            if (positionChanged || groundChanged) {
                this.sendMovement(teleported);
            }
            if (this.head != null && changed) {
                this.updateHead(teleported);
            }
        } else if (changed) {
            this.movementTicks = this.teleportDuration;
        }
    }

    @Override
    public void updateHeadLookRotation(float headYaw) {
        // 展示实体没有独立的头部朝向
    }

    @Override
    public void setVehicle(Entity vehicle) {
        if (vehicle != this.vehicle) {
            this.seatOffset = null;
        }
        super.setVehicle(vehicle);
    }

    @Override
    public void setRiderSeatPosition(Vector3f offset) {
        this.seatOffset = offset;
        super.setRiderSeatPosition(offset);
    }

    private void renderRotation(float yaw, float pitch) {
        if (yaw != this.renderYaw || pitch != this.renderPitch) {
            this.renderYaw = yaw;
            this.renderPitch = pitch;
            this.orientationDirty = true;
        }
    }

    private void sendMovement(boolean teleported) {
        if (this.valid) {
            MoveEntityAbsolutePacket packet = new MoveEntityAbsolutePacket();
            packet.setRuntimeEntityId(this.geyserId);
            packet.setPosition(this.bedrockPosition());
            packet.setRotation(Vector3f.ZERO);
            packet.setOnGround(this.onGround);
            packet.setTeleported(teleported);
            this.session.sendUpstreamPacket(packet);
        }
    }

    @Override
    public Vector3f bedrockPosition() {
        float offset = this.getOffset();
        return offset == 0 ? this.renderPosition : this.renderPosition.up(offset);
    }

    @Override
    public Vector3f bedrockRotation() {
        // 世界朝向由展示骨骼承担，避免实体自身的 yaw 重复作用于局部平移。
        return Vector3f.ZERO;
    }

    @Override
    public void addAdditionalSpawnData(AddEntityPacket packet) {
        super.addAdditionalSpawnData(packet);
        packet.getMetadata().put(EntityDataTypes.WIDTH, this.getBoundingBoxWidth());
        packet.getMetadata().put(EntityDataTypes.HEIGHT, this.getBoundingBoxHeight());
        if (this.vehicle != null && this.seatOffset != null) {
            packet.getMetadata().put(EntityDataTypes.SEAT_OFFSET, this.seatOffset);
        }
        packet.setRotation(Vector2f.ZERO);
        packet.setHeadRotation(0);
        packet.setBodyRotation(0);
    }
}
