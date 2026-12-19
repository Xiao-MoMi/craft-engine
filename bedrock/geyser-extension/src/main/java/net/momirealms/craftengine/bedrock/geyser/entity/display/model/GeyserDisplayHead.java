package net.momirealms.craftengine.bedrock.geyser.entity.display.model;

import net.momirealms.craftengine.bedrock.geyser.entity.display.DisplayPose;
import net.momirealms.craftengine.bedrock.geyser.entity.display.model.GeyserModelDisplayManager.Appearance;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityDataTypes;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityFlag;
import org.geysermc.geyser.entity.VanillaEntities;
import org.geysermc.geyser.entity.spawn.EntitySpawnContext;
import org.geysermc.geyser.entity.type.player.SkullPlayerEntity;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.skin.SkinManager;
import org.geysermc.geyser.skin.SkullSkinManager;
import org.geysermc.mcprotocollib.auth.GameProfile;
import org.geysermc.mcprotocollib.auth.texture.Texture;
import org.geysermc.mcprotocollib.auth.texture.TextureType;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.ResolvableProfile;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class GeyserDisplayHead extends SkullPlayerEntity {
    final DisplayHeadTransform transform;
    private String skinUrl;
    private Vector3f lastBase;

    GeyserDisplayHead(GeyserSession session, DisplayPose pose) {
        super(EntitySpawnContext.DUMMY_CONTEXT.apply(session, UUID.randomUUID(), VanillaEntities.PLAYER));
        this.transform = new DisplayHeadTransform(pose);
    }

    static boolean sameProfile(@Nullable ResolvableProfile first, @Nullable ResolvableProfile second) {
        if (first == second) {
            return true;
        }
        if (first == null || !first.equals(second)) {
            return false;
        }
        // GameProfile.equals 只比较名称和 UUID，同一玩家也能携带不同头颅纹理。
        GameProfile.Property before = first.getProfile().getProperty("textures");
        GameProfile.Property after = second.getProfile().getProperty("textures");
        return before == after || (before != null && after != null && before.getValue().equals(after.getValue()));
    }

    @Override
    public String getSkinUrl() {
        return this.skinUrl;
    }

    void spawn(Vector3f base, ResolvableProfile profile, Runnable onReady) {
        this.setPosition(base);
        this.spawnEntity();
        SkinManager.resolveProfile(profile).whenComplete((resolved, error) ->
                this.session.ensureInEventLoop(() -> this.loadSkin(resolved, onReady)));
    }

    private void loadSkin(@Nullable GameProfile profile, Runnable onReady) {
        if (!this.valid) {
            return;
        }
        Texture texture = profile == null ? null : SkinManager.getTextureDataFromProfile(profile, TextureType.SKIN);
        if (texture == null || texture.getURL() == null) {
            this.despawnEntity();
            return;
        }
        this.skinUrl = texture.getURL();
        SkullSkinManager.requestAndHandleSkin(this, this.session, skin -> {
            if (skin.failed()) {
                this.session.ensureInEventLoop(this::despawnEntity);
                return;
            }
            // 与 Geyser 原生头颅一致，等客户端应用皮肤后再替换默认装备。
            this.session.scheduleInEventLoop(() -> {
                if (this.valid) {
                    this.setFlag(EntityFlag.INVISIBLE, false);
                    onReady.run();
                    this.updateBedrockMetadata();
                }
            }, 250, TimeUnit.MILLISECONDS);
        });
    }

    boolean showing() {
        return this.valid && !this.getFlag(EntityFlag.INVISIBLE);
    }

    void place(Vector3f base, Appearance appearance, float yaw, float pitch, boolean teleported) {
        if (!this.valid) {
            return;
        }
        float previousScale = this.transform.scale();
        boolean placementChanged = this.transform.updatePlacement(appearance, yaw, pitch);
        if (!placementChanged && base.equals(this.lastBase)) {
            return;
        }
        if (this.lastBase == null || this.transform.scale() != previousScale) {
            // SkullPlayerEntity 跳过了生物属性初始化，setScale 会乘以未初始化的 attributeScale。
            this.metadata.put(EntityDataTypes.SCALE, this.transform.scale() * 1.08f);
            this.updateBedrockMetadata();
        }
        this.lastBase = base;
        this.moveAbsoluteRaw(
                base.add(this.transform.offset()),
                this.transform.heading(),
                0,
                this.transform.heading(),
                true,
                teleported
        );
    }
}
