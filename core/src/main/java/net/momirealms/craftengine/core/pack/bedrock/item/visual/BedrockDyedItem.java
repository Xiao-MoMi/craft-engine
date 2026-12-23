package net.momirealms.craftengine.core.pack.bedrock.item.visual;

import net.momirealms.craftengine.bedrock.BedrockTintSource;
import net.momirealms.craftengine.core.pack.bedrock.item.BedrockItemGenerationContext;
import net.momirealms.craftengine.core.pack.bedrock.item.GeneratedItemVariant;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemBindingCondition;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemBindingRule;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemRenderTarget;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockItemGeometry;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModel;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModelResources;
import net.momirealms.craftengine.core.pack.bedrock.texture.JavaPackTextureSource;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureUsage;
import net.momirealms.craftengine.core.pack.model.definition.tint.Tint;
import net.momirealms.craftengine.core.pack.model.generation.display.DisplayPosition;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.Key;

import java.io.IOException;
import java.util.List;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

public final class BedrockDyedItem {
    private BedrockDyedItem() {
    }

    @SuppressWarnings("DeconstructionCanBeUsed")
    public static boolean hasDye(List<ItemBindingRule> rules) {
        for (ItemBindingRule rule : rules) {
            if (rule.target() instanceof ItemRenderTarget.Model model) {
                for (Tint tint : model.tints()) {
                    if (JavaPackTextureSource.tintSource(tint) != BedrockTintSource.NONE) {
                        return true;
                    }
                }
            } else if (rule.target() instanceof ItemRenderTarget.Composite composite && hasDye(composite.parts())) {
                return true;
            }
        }
        return false;
    }

    public static GeneratedItemVariant writeIcon(
            Key id,
            List<ItemBindingCondition> conditions,
            List<ItemBindingRule> parts,
            JavaModelResources resources,
            BedrockItemGenerationContext context,
            DisplayPosition view,
            int defaultColor
    ) throws IOException {
        BedrockItemGeometryBuilder mesh = new BedrockItemGeometryBuilder(resources.models(), resources.textures(), TextureUsage.ITEM, true);
        int size = Config.bedrockItemIconSize();
        if (useOriginalTextures(parts, resources)) {
            mesh.useOriginalTextures();
        } else {
            size = resources.textures().rescale().targetSize(size);
        }
        BedrockDyedItemIcon icon = new BedrockDyedItemIcon(size);
        for (ItemBindingRule part : parts) {
            BedrockItemGeometry geometry = mesh.build(part, true);
            icon.render(geometry, mesh.materials(), view);
        }
        String texture = icon.write(id, context.assets().textures());
        return new GeneratedItemVariant(id, conditions, texture, null, defaultColor);
    }

    private static boolean useOriginalTextures(List<ItemBindingRule> parts, JavaModelResources resources) throws IOException {
        JavaPackTextureSource textures = resources.textures();
        if (!textures.rescale().hasExclusions()) {
            return false;
        }
        for (ItemBindingRule part : parts) {
            JavaModel model = ((ItemRenderTarget.Model) part.target()).resolve(resources.models());
            if (model.kind() == JavaModel.GeometryKind.GENERATED) {
                for (JavaModel.Texture layer : resources.models().resolveLayers(model)) {
                    if (textures.read(layer, TextureUsage.ITEM).rescaleExcluded()) {
                        return true;
                    }
                }
            } else if (model.kind() == JavaModel.GeometryKind.ELEMENTS) {
                for (JavaModel.Element element : model.elements()) {
                    for (JavaModel.Face face : element.faces().values()) {
                        if (textures.read(face.texture(), TextureUsage.ITEM).rescaleExcluded()) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    public static String colorScript() {
        return "variable.ce_hand_dye = context.item_slot == 'off_hand' ? (" + viewColor(OFF_HAND_DYE) + ")"
                + " : (context.item_slot == 'main_hand' ? (" + viewColor(MAIN_HAND_DYE) + ")"
                + " : (context.item_slot == 'head' ? (" + propertyColor(HEAD_DYE) + ") : -1));";
    }

    private static String viewColor(String property) {
        return "context.is_first_person ? (" + propertyColor(property) + ") : (" + propertyColor(property + "_third") + ")";
    }

    private static String propertyColor(String property) {
        String owner = "context.owning_entity->query.";
        String high = owner + "property('" + property + "_r')";
        return owner + "has_property('" + property + "_r') && " + high + " >= 0 ? " + high + " * 65536 + " + owner + "property('" + property + "_gb') : -1";
    }
}
