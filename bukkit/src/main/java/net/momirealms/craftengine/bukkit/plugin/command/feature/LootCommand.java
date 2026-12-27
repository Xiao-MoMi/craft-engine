package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.block.entity.SimpleStorageBlockEntityController;
import net.momirealms.craftengine.bukkit.loot.DatapackLootTable;
import net.momirealms.craftengine.bukkit.plugin.command.TargetCommand;
import net.momirealms.craftengine.bukkit.plugin.command.parser.LocationParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.world.BukkitWorldManager;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.Entity;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import net.momirealms.craftengine.proxy.minecraft.server.commands.LootCommandProxy;
import net.momirealms.craftengine.proxy.minecraft.world.ContainerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.storage.loot.LootParamsProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.storage.loot.LootTableProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.storage.loot.parameters.LootContextParamSetsProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.storage.loot.parameters.LootContextParamsProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.Inventory;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class LootCommand extends TargetCommand {

    public LootCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder.literal("insert")
                .required("location", LocationParser.INSTANCE)
                .literal("loot")
                .required("table", NamespacedKeyParser.INSTANCE)
                .flag(FlagKeys.SILENT_FLAG)
                .handler(this::execute);
    }

    private void execute(CommandContext context) {
        Location target = context.get("location");
        Key id = KeyUtils.namespacedKeyToKey(context.get("table"));
        Object table = DatapackLootTable.resolve(id);
        if (table == LootTableProxy.EMPTY) {
            this.handleFailure(context, MessageConstants.COMMAND_LOOT_UNKNOWN_TABLE, Component.text(id.asString()));
            return;
        }
        CommandSourceStack source = context.source();
        WorldPosition origin = source.position();
        Entity entity = source.entity();
        World world = target.getWorld();
        BlockPos pos = LocationUtils.toBlockPos(target);
        // 战利品条件可能同时访问命令来源位置和执行实体，容器则可能位于另一个区域。
        CompletableFuture<Outcome> result = this.supplyAt(LocationUtils.toLocation(origin), () -> {
            if (VersionHelper.hasFoliaPatch && entity != null && (!(entity.platformEntity() instanceof org.bukkit.entity.Entity executor) || !Bukkit.isOwnedByCurrentRegion(executor))) {
                return CompletableFuture.completedFuture(Outcome.failure(MessageConstants.COMMAND_REGION_UNAVAILABLE));
            }
            Object builder = LootParamsProxy.BuilderProxy.INSTANCE.newInstance(CraftWorldProxy.INSTANCE.getWorld(world));
            if (entity != null) {
                LootParamsProxy.BuilderProxy.INSTANCE.withParameter(builder, LootContextParamsProxy.THIS_ENTITY, entity.minecraftEntity());
            }
            LootParamsProxy.BuilderProxy.INSTANCE.withParameter(builder, LootContextParamsProxy.ORIGIN, Vec3Proxy.INSTANCE.newInstance(origin.x(), origin.y(), origin.z()));
            Object params = LootParamsProxy.BuilderProxy.INSTANCE.create(builder, LootContextParamSetsProxy.CHEST);
            List<Object> drops = LootTableProxy.INSTANCE.getRandomItems(table, params);
            return this.supplyAt(target, () -> this.insert(world, pos, drops));
        }).thenCompose(insertion -> insertion);
        this.complete(context, result);
    }

    private Outcome insert(World world, BlockPos pos, List<Object> drops) {
        if (!world.isChunkLoaded(pos.x >> 4, pos.z >> 4)) {
            return Outcome.failure(MessageConstants.COMMAND_CHUNK_NOT_LOADED);
        }
        CEWorld storageWorld = BukkitWorldManager.instance().getStorageWorld(world);
        BlockEntity blockEntity = storageWorld == null ? null : storageWorld.getBlockEntityAtIfLoaded(pos);
        Object container;
        if (blockEntity != null) {
            SimpleStorageBlockEntityController storage = blockEntity.controller.get(SimpleStorageBlockEntityController.class, 0);
            Inventory inventory = storage == null ? null : storage.inventory();
            if (inventory == null) {
                return Outcome.failure(MessageConstants.COMMAND_LOOT_NOT_CONTAINER);
            }
            if (!storage.allowsInput()) {
                return Outcome.failure(MessageConstants.COMMAND_LOOT_INPUT_DISABLED);
            }
            container = CraftInventoryProxy.INSTANCE.getInventory(inventory);
        } else {
            container = BlockGetterProxy.INSTANCE.getBlockEntity(CraftWorldProxy.INSTANCE.getWorld(world), LocationUtils.toBlockPos(pos));
            if (!ContainerProxy.CLASS.isInstance(container)) {
                return Outcome.failure(MessageConstants.COMMAND_LOOT_NOT_CONTAINER);
            }
        }
        int insertedStacks = 0;
        for (Object drop : drops) {
            if (LootCommandProxy.INSTANCE.distributeToContainer(container, drop)) {
                ContainerProxy.INSTANCE.setChanged(container);
                insertedStacks++;
            }
        }
        Component message = MessageConstants.COMMAND_LOOT_INSERTED.arguments(Component.text(insertedStacks));
        if (insertedStacks > 0) {
            return Outcome.changed(message);
        }
        return drops.isEmpty() ? Outcome.success(message) : Outcome.failure(message);
    }

    @Override
    public String getFeatureID() {
        return "loot";
    }
}
