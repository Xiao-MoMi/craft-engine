package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.momirealms.craftengine.bukkit.plugin.command.TargetCommand;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.util.RegistryUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehavior;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.BlockEntityRenderer;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandFlag;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.core.RegistryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.RegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.resources.ResourceKeyProxy;
import net.momirealms.craftengine.proxy.minecraft.tags.TagKeyProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class DebugTargetBlockCommand extends TargetCommand {

    public DebugTargetBlockCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .flag(CommandFlag.of("this"))
                .handler(context -> {
                    WorldPosition position = context.source().position();
                    Location location = LocationUtils.toLocation(position);
                    boolean current = context.flags().hasFlag("this");
                    if (!current) {
                        location.add(0, this.requirePlayer(context).platformPlayer().getEyeHeight(), 0);
                    }
                    this.runAt(context, location, () -> this.inspect(position, location, current));
                });
    }

    private Outcome inspect(WorldPosition position, Location location, boolean current) {
        Block block;
        if (current) {
            block = location.getBlock();
        } else {
            int x = location.getBlockX();
            int z = location.getBlockZ();
            if (!ownsChunks(location.getWorld(), (x - 10) >> 4, (z - 10) >> 4, (x + 10) >> 4, (z + 10) >> 4)) {
                return Outcome.failure(MessageConstants.COMMAND_REGION_UNAVAILABLE);
            }
            RayTraceResult result = location.getWorld().rayTraceBlocks(location, location.getDirection(), 10);
            block = result == null ? null : result.getHitBlock();
            if (block == null) {
                return Outcome.failure(DebugCommandOutput.error("No block found within 10 blocks"));
            }
        }
        List<Component> output = new ArrayList<>();
        Object blockState = BlockStateUtils.getBlockState(block);
        Object blockOwner = BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getBlock(blockState);
        Object identifier = RegistryProxy.INSTANCE.getKey(BuiltInRegistriesProxy.BLOCK, blockOwner);
        String minecraftState = BlockStateUtils.isCustomBlock(blockState) ? identifier.toString() : BlockStateUtils.toBlockStateWrapper(blockState).getAsString();
        Location target = block.getLocation();
        output.add(DebugCommandOutput.title("Target Block"));
        output.add(DebugCommandOutput.value("Location", formatLocation(target)));
        output.add(DebugCommandOutput.section("Minecraft"));
        output.add(DebugCommandOutput.value(2, "State", minecraftState));
        Object holder = Objects.requireNonNull(RegistryUtils.getHolder(BuiltInRegistriesProxy.BLOCK, ResourceKeyProxy.INSTANCE.create(RegistriesProxy.BLOCK, identifier)));
        String descriptionId = BlockStateUtils.getDescriptionId(blockState);
        Component translatedName = Component.translatable(descriptionId, DebugCommandOutput.accentColor())
                .hoverEvent(Component.translatable("chat.copy.click", DebugCommandOutput.textColor()))
                .clickEvent(ClickEvent.copyToClipboard(descriptionId));
        output.add(DebugCommandOutput.value(2, "Name", translatedName));
        CEWorld world = position.world().storageWorld();
        BlockPos blockPos = LocationUtils.toBlockPos(target);
        ImmutableBlockState immutableBlockState = BlockStateUtils.getNullableCustomBlockState(blockState);
        if (immutableBlockState != null) {
            output.add(DebugCommandOutput.section("Custom"));
            String bState = immutableBlockState.toString();
            output.add(DebugCommandOutput.value(2, "State", bState));
            output.add(DebugCommandOutput.value(2, "Visual state", immutableBlockState.visualBlockState().getAsString()));
            List<BlockBehavior> behaviors = new ArrayList<>();
            immutableBlockState.behavior().let(BlockBehavior.class, behaviors::add);
            output.add(DebugCommandOutput.section(2, "Behaviors (" + behaviors.size() + ")"));
            if (behaviors.isEmpty()) {
                output.add(DebugCommandOutput.empty(3));
            } else {
                for (BlockBehavior behavior : behaviors) {
                    String name = behavior.getClass().getSimpleName();
                    output.add(DebugCommandOutput.listItem(3, name));
                }
            }
            BlockEntity blockEntity = world.getBlockEntityAtIfLoaded(blockPos);
            if (blockEntity != null) {
                boolean valid = blockEntity.isValid();
                output.add(DebugCommandOutput.section(2, "Block Entity"));
                output.add(DebugCommandOutput.value(3, "Valid", DebugCommandOutput.booleanValue(valid)));
                CEChunk chunk = world.getChunkAtIfLoaded(blockPos);
                if (chunk != null) {
                    output.add(DebugCommandOutput.value(3, "Sync ticker", formatTickerState(chunk.isSyncBlockEntitySleeping(blockPos))));
                    output.add(DebugCommandOutput.value(3, "Async ticker", formatTickerState(chunk.isAsyncBlockEntitySleeping(blockPos))));
                }
                BlockEntityRenderer renderer = blockEntity.dynamicRenderer();
                if (renderer != null) {
                    BlockEntityElement[] elements = renderer.elements();
                    if (elements.length > 0) {
                        output.add(DebugCommandOutput.section(3, "Renderer Elements (" + elements.length + ")"));
                        for (BlockEntityElement element : elements) {
                            String name = element.getClass().getSimpleName();
                            output.add(DebugCommandOutput.listItem(4, name));
                        }
                    }
                }
                if (blockEntity.controller != null) {
                    List<BlockEntityController> controllers = new ArrayList<>();
                    blockEntity.controller.let(BlockEntityController.class, controllers::add);
                    if (!controllers.isEmpty()) {
                        output.add(DebugCommandOutput.section(3, "Controllers (" + controllers.size() + ")"));
                        for (BlockEntityController controller : controllers) {
                            String name = controller.getClass().getSimpleName();
                            output.add(DebugCommandOutput.listItem(4, name));
                        }
                    }
                }
            }
        }
        if (HolderProxy.ReferenceProxy.CLASS.isInstance(holder)) {
            Set<Object> tags = RegistryUtils.getHolderTags(holder);
            output.add(DebugCommandOutput.section("Tags (" + tags.size() + ")"));
            if (tags.isEmpty()) {
                output.add(DebugCommandOutput.empty(2));
            } else {
                for (Object tag : tags) {
                    String stringTag = TagKeyProxy.INSTANCE.getLocation(tag).toString();
                    output.add(DebugCommandOutput.listItem(2, stringTag));
                }
            }
            ImmutableBlockState dataInCache = world.getBlockStateAtIfLoaded(blockPos);
            output.add(DebugCommandOutput.status("Stored by CraftEngine", dataInCache != null && !dataInCache.isEmpty()));
        }
        return Outcome.success(Component.join(JoinConfiguration.newlines(), output));
    }

    private static String formatTickerState(Boolean sleeping) {
        return sleeping == null ? "None" : (sleeping ? "Sleeping" : "Awake");
    }

    private static String formatLocation(Location location) {
        return location.getWorld().getName() + " @ " + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ();
    }

    @Override
    public String getFeatureID() {
        return "debug_target_block";
    }
}
