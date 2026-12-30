package net.momirealms.craftengine.proxy.minecraft.world.level.block.state;

import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.core.TypedInstanceProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerLevelProxy;
import net.momirealms.craftengine.proxy.minecraft.tags.TagKeyProxy;
import net.momirealms.craftengine.proxy.minecraft.util.RandomSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelAccessorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelReaderProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SupportTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.pathfinder.PathComputationTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.CollisionContextProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.*;
import org.bukkit.block.data.BlockData;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

@ReflectionProxy(name = "net.minecraft.world.level.block.state.BlockBehaviour")
public interface BlockBehaviourProxy {
    BlockBehaviourProxy INSTANCE = ASMProxyFactory.create(BlockBehaviourProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.level.block.state.BlockBehaviour");

    @FieldGetter(name = "hasCollision")
    boolean hasCollision(Object target);

    @FieldSetter(name = "hasCollision")
    void setHasCollision(Object target, boolean hasCollision);

    @FieldGetter(name = "isRandomlyTicking")
    boolean isRandomlyTicking(Object target);

    @FieldSetter(name = "isRandomlyTicking")
    void setIsRandomlyTicking(Object target, boolean isRandomlyTicking);

    @FieldGetter(name = "explosionResistance")
    float getExplosionResistance(Object target);

    @FieldSetter(name = "explosionResistance")
    void setExplosionResistance(Object target, float resistance);

    @FieldGetter(name = "soundType", activeIf = "max_version=26.3")
    Object getSoundType(Object target);

    @FieldSetter(name = "soundType", activeIf = "max_version=26.3")
    void setSoundType(Object target, Object soundType);

    @FieldSetter(name = "blockSoundSet", activeIf = "min_version=26.4")
    void setBlockSoundSet(Object target, Optional<Object> key);

    @FieldGetter(name = "friction")
    float getFriction(Object target);

    @FieldSetter(name = "friction")
    void setFriction(Object target, float friction);

    @FieldGetter(name = "speedFactor")
    float getSpeedFactor(Object target);

    @FieldSetter(name = "speedFactor")
    void setSpeedFactor(Object target, float speedFactor);

    @FieldGetter(name = "jumpFactor")
    float getJumpFactor(Object target);

    @FieldSetter(name = "jumpFactor")
    void setJumpFactor(Object target, float jumpFactor);

    @FieldGetter(name = "descriptionId", activeIf = "min_version=1.21.2")
    String getDescriptionId(Object target);

    @FieldSetter(name = "descriptionId", activeIf = "min_version=1.21.2")
    void setDescriptionId(Object target, String descriptionId);

    @FieldGetter(name = "bounceRestitution", activeIf = "min_version=26.2")
    float getBounceRestitution(Object target);

    @FieldSetter(name = "bounceRestitution", activeIf = "min_version=26.2")
    void setBounceRestitution(Object target, float bounceRestitution);

    @ReflectionProxy(name = "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase")
    interface BlockStateBaseProxy extends StateHolderProxy, TypedInstanceProxy {
        BlockStateBaseProxy INSTANCE = ASMProxyFactory.create(BlockStateBaseProxy.class);
        Class<?> CLASS = SparrowClass.find("net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase");

        @FieldGetter(name = "lightEmission")
        int getLightEmission(Object target);

        @FieldSetter(name = "lightEmission")
        void setLightEmission(Object target, int lightEmission);

        @FieldGetter(name = "useShapeForLightOcclusion")
        boolean isUseShapeForLightOcclusion(Object target);

        @FieldSetter(name = "useShapeForLightOcclusion")
        void setUseShapeForLightOcclusion(Object target, boolean useShapeForLightOcclusion);

        @FieldGetter(name = "isAir")
        boolean isAir(Object target);

        @FieldSetter(name = "isAir")
        void setIsAir(Object target, boolean isAir);

        @FieldGetter(name = "ignitedByLava")
        boolean isIgnitedByLava(Object target);

        @FieldSetter(name = "ignitedByLava")
        void setIgnitedByLava(Object target, boolean ignitedByLava);

        @FieldGetter(name = "liquid")
        boolean isLiquid(Object target);

        @FieldSetter(name = "liquid")
        void setLiquid(Object target, boolean liquid);

        @FieldGetter(name = "legacySolid")
        boolean isLegacySolid(Object target);

        @FieldSetter(name = "legacySolid")
        void setLegacySolid(Object target, boolean legacySolid);

        @FieldGetter(name = "pushReaction")
        Object getPushReaction(Object target);

        @FieldSetter(name = "pushReaction")
        void setPushReaction(Object target, Object pushReaction);

        @FieldGetter(name = "mapColor")
        Object getMapColor(Object target);

        @FieldSetter(name = "mapColor")
        void setMapColor(Object target, Object mapColor);

        @FieldGetter(name = "destroySpeed")
        float getDestroySpeed(Object target);

        @FieldSetter(name = "destroySpeed")
        void setDestroySpeed(Object target, float destroySpeed);

        @FieldGetter(name = "requiresCorrectToolForDrops")
        boolean isRequiresCorrectToolForDrops(Object target);

        @FieldSetter(name = "requiresCorrectToolForDrops")
        void setRequiresCorrectToolForDrops(Object target, boolean requiresCorrectToolForDrops);

        @FieldGetter(name = "canOcclude")
        boolean isCanOcclude(Object target);

        @FieldSetter(name = "canOcclude")
        void setCanOcclude(Object target, boolean canOcclude);

        @FieldGetter(name = "isRedstoneConductor")
        Object getIsRedstoneConductor(Object target);

        @FieldSetter(name = "isRedstoneConductor")
        void setIsRedstoneConductor(Object target, Object isRedstoneConductor);

        @FieldGetter(name = "isSuffocating")
        Object getIsSuffocating(Object target);

        @FieldSetter(name = "isSuffocating")
        void setIsSuffocating(Object target, Object isSuffocating);

        @FieldGetter(name = "isViewBlocking")
        Object getIsViewBlocking(Object target);

        @FieldSetter(name = "isViewBlocking")
        void setIsViewBlocking(Object target, Object isViewBlocking);

        @FieldGetter(name = {"postProcess", "hasPostProcess"})
        Object getHasPostProcess(Object target);

        @FieldSetter(name = {"postProcess", "hasPostProcess"})
        void setHasPostProcess(Object target, Object hasPostProcess);

        @FieldGetter(name = "emissiveRendering")
        Object getEmissiveRendering(Object target);

        @FieldSetter(name = "emissiveRendering")
        void setEmissiveRendering(Object target, Object emissiveRendering);

        @FieldGetter(name = "offsetFunction")
        Object getOffsetFunction(Object target);

        @FieldSetter(name = "offsetFunction")
        void setOffsetFunction(Object target, Object offsetFunction);

        @FieldGetter(name = "instrument")
        Object getInstrument(Object target);

        @FieldSetter(name = "instrument")
        void setInstrument(Object target, Object instrument);

        @FieldGetter(name = "replaceable")
        boolean isReplaceable(Object target);

        @MethodInvoker(name = "canBeReplaced", activeIf = "min_version=26.3")
        boolean canBeReplaced(Object target);

        @FieldSetter(name = "replaceable")
        void setReplaceable(Object target, boolean replaceable);

        @FieldGetter(name = "fluidState")
        Object getFluidState(Object target);

        @FieldSetter(name = "fluidState")
        void setFluidState(Object target, Object fluidState);

        @FieldGetter(name = "isRandomlyTicking")
        boolean isRandomlyTicking(Object target);

        @FieldSetter(name = "isRandomlyTicking")
        void setIsRandomlyTicking(Object target, boolean isRandomlyTicking);

        @FieldGetter(name = "solidRender", activeIf = "min_version=1.21.2")
        boolean isSolidRender(Object target);

        @FieldSetter(name = "solidRender", activeIf = "min_version=1.21.2")
        void setSolidRender(Object target, boolean solidRender);

        @FieldGetter(name = "occlusionShape", activeIf = "min_version=1.21.2")
        Object getOcclusionShape(Object target);

        @FieldSetter(name = "occlusionShape", activeIf = "min_version=1.21.2")
        void setOcclusionShape(Object target, Object occlusionShape);

        @FieldGetter(name = "propagatesSkylightDown", activeIf = "min_version=1.21.2")
        boolean isPropagatesSkylightDown(Object target);

        @FieldSetter(name = "propagatesSkylightDown", activeIf = "min_version=1.21.2")
        void setPropagatesSkylightDown(Object target, boolean propagatesSkylightDown);

        @FieldGetter(name = {"lightDampening", "lightBlock"}, activeIf = "min_version=1.21.2")
        int getLightDampening$0(Object target);

        @FieldSetter(name = {"lightDampening", "lightBlock"}, activeIf = "min_version=1.21.2")
        void setLightDampening(Object target, int lightBlock);

        @FieldGetter(name = "shapeExceedsCube", activeIf = "has_patch=paper")
        boolean isShapeExceedsCube(Object target);

        @FieldSetter(name = "shapeExceedsCube", activeIf = "has_patch=paper")
        void setShapeExceedsCube(Object target, boolean shapeExceedsCube);

        @FieldGetter(name = "cache")
        Object getCache(Object target);

        @FieldSetter(name = "cache")
        void setCache(Object target, Object cache);

        @FieldGetter(name = {"conditionallyFullOpaque", "isConditionallyFullOpaque"}, activeIf = "max_version=1.21.1")
        boolean isConditionallyFullOpaque(Object target);

        @FieldSetter(name = {"conditionallyFullOpaque", "isConditionallyFullOpaque"}, activeIf = "max_version=1.21.1")
        void setConditionallyFullOpaque(Object target, boolean conditionallyFullOpaque);

        @FieldGetter(name = "opacityIfCached", activeIf = "max_version=1.21.1")
        int getOpacityIfCached(Object target);

        @FieldSetter(name = "opacityIfCached", activeIf = "max_version=1.21.1")
        void setOpacityIfCached(Object target, int opacityIfCached);

        @MethodInvoker(name = "initCache")
        void initCache(Object target);

        @MethodInvoker(name = "hasLargeCollisionShape")
        boolean hasLargeCollisionShape(Object target);

        @MethodInvoker(name = "getBlockCollisionBehavior", activeIf = "max_version=1.20.1 && has_patch=paper")
        long getBlockCollisionBehavior(Object target);

        @MethodInvoker(name = {"getLightDampening", "getLightBlock"}, activeIf = "min_version=1.21.2")
        int getLightDampening$1(Object target);

        @MethodInvoker(name = "getLightBlock", activeIf = "max_version=1.21.1")
        int getLightBlock(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos);

        @MethodInvoker(name = "randomTick")
        void randomTick(Object target, @Type(clazz = ServerLevelProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = RandomSourceProxy.class) Object random);

        @MethodInvoker(name = "getSounds", activeIf = "min_version=26.4")
        Optional<Object> getSounds(Object target);

        @MethodInvoker(name = "getSoundType", activeIf = "max_version=26.3")
        Object getSoundType(Object target);

        @MethodInvoker(name = "is", activeIf = "max_version=1.21.11")
        boolean is$0(Object target, @Type(clazz = BlockProxy.class) Object block);

        @MethodInvoker(name = "isPathfindable", activeIf = "min_version=1.20.5")
        boolean isPathfindable(Object target, @Type(clazz = PathComputationTypeProxy.class) Object type);

        @MethodInvoker(name = "isPathfindable", activeIf = "max_version=1.20.4")
        boolean isPathfindable(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = PathComputationTypeProxy.class) Object type);

        @MethodInvoker(name = "isFaceSturdy")
        boolean isFaceSturdy(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = DirectionProxy.class) Object face, @Type(clazz = SupportTypeProxy.class) Object supportType);

        @MethodInvoker(name = "is", activeIf = "max_version=1.21.11")
        boolean is$1(Object target, @Type(clazz = TagKeyProxy.class) Object tag);

        @MethodInvoker(name = "isCollisionShapeFullBlock")
        boolean isCollisionShapeFullBlock(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos);

        @MethodInvoker(name = "canSurvive")
        boolean canSurvive(Object target, @Type(clazz = LevelReaderProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos);

        @MethodInvoker(name = "isSignalSource")
        boolean isSignalSource(Object target);

        @MethodInvoker(name = "isRedstoneConductor")
        boolean isRedstoneConductor(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos);

        @MethodInvoker(name = "shouldRedstoneWireConnectTo", activeIf = "min_version=26.3")
        boolean shouldRedstoneWireConnectTo(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos, @Nullable @Type(clazz = DirectionProxy.class) Object direction);

        @MethodInvoker(name = "getOwnSignal", activeIf = "min_version=26.2")
        int getOwnSignal(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos);

        @MethodInvoker(name = "getSignal")
        int getSignal(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = DirectionProxy.class) Object direction);

        @MethodInvoker(name = "getDirectSignal")
        int getDirectSignal(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = DirectionProxy.class) Object direction);

        @MethodInvoker(name = "hasAnalogOutputSignal")
        boolean hasAnalogOutputSignal(Object target);

        @MethodInvoker(name = "getAnalogOutputSignal", activeIf = "min_version=1.21.9")
        int getAnalogOutputSignal(Object target, @Type(clazz = LevelProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = DirectionProxy.class) Object direction);

        @MethodInvoker(name = "getAnalogOutputSignal", activeIf = "max_version=1.21.8")
        int getAnalogOutputSignal(Object target, @Type(clazz = LevelProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos);

        @MethodInvoker(name = "getShape")
        Object getShape(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = CollisionContextProxy.class) Object context);

        @MethodInvoker(name = "getCollisionShape")
        Object getCollisionShape(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = CollisionContextProxy.class) Object context);

        @MethodInvoker(name = "getBlockSupportShape")
        Object getBlockSupportShape(Object target, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos);

        @MethodInvoker(name = "getBlock")
        Object getBlock(Object target);

        @MethodInvoker(name = "onPlace")
        void onPlace(Object target, @Type(clazz = LevelProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = BlockStateProxy.class) Object oldState, boolean movedByPiston);

        @MethodInvoker(name = "getDestroyProgress")
        float getDestroyProgress(Object target, @Type(clazz = PlayerProxy.class) Object player, @Type(clazz = BlockGetterProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos);

        @MethodInvoker(name = "updateNeighbourShapes")
        void updateNeighbourShapes(Object target, @Type(clazz = LevelAccessorProxy.class) Object world, @Type(clazz = BlockPosProxy.class) Object pos, int flags, int maxUpdateDepth);

        @MethodInvoker(name = "hasBlockEntity")
        boolean hasBlockEntity(Object target);

        @MethodInvoker(name = {"asBlockData", "createCraftBlockData"}, activeIf = "has_patch=paper")
        BlockData asBlockData(Object target);

        @ReflectionProxy(name = "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase$Cache")
        interface CacheProxy {
            CacheProxy INSTANCE = ASMProxyFactory.create(CacheProxy.class);

            @FieldGetter(name = "lightBlock", activeIf = "max_version=1.21.1")
            int getLightBlock(Object target);

            @FieldSetter(name = "lightBlock", activeIf = "max_version=1.21.1")
            void setLightBlock(Object target, int lightBlock);

            @FieldGetter(name = "propagatesSkylightDown", activeIf = "max_version=1.21.1")
            boolean propagatesSkylightDown(Object target);

            @FieldSetter(name = "propagatesSkylightDown", activeIf = "max_version=1.21.1")
            void setPropagatesSkylightDown(Object target, boolean propagatesSkylightDown);
        }
    }

    @ReflectionProxy(name = "net.minecraft.world.level.block.state.BlockBehaviour$Properties")
    interface PropertiesProxy {
        PropertiesProxy INSTANCE = ASMProxyFactory.create(PropertiesProxy.class);
        Class<?> CLASS = SparrowClass.find("net.minecraft.world.level.block.state.BlockBehaviour$Properties");

        @MethodInvoker(name = "of", isStatic = true)
        Object of();

        @FieldSetter(name = "id", activeIf = "min_version=1.21.2")
        void setId(Object target, Object id);
    }

    @ReflectionProxy(name = "net.minecraft.world.level.block.state.BlockBehaviour$StatePredicate")
    interface StatePredicateProxy {
        Class<?> CLASS = SparrowClass.find("net.minecraft.world.level.block.state.BlockBehaviour$StatePredicate");
    }
    @ReflectionProxy(name = "net.minecraft.world.level.block.state.BlockBehaviour$StateArgumentPredicate", activeIf = "min_version=26.3")
    interface StateArgumentPredicateProxy {
        Class<?> CLASS = SparrowClass.find("net.minecraft.world.level.block.state.BlockBehaviour$StateArgumentPredicate");
    }
}
