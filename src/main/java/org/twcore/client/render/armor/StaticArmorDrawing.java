package org.twcore.client.render.armor;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.DyeableArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 静态盔甲渲染的实现：持有两份模型与纹饰图集，把一件盔甲按槽位分层画出来。
 *
 * <p>
 * 对外的门面在 {@link org.twcore.client.api.render.armor.StaticArmorRenderer}，
 * 这里放绘制细节与贴图命名规则，调用者不必关心。
 * </p>
 */
public final class StaticArmorDrawing {
    /** 贴图路径缓存：同一路径每次算出的编号固定。 */
    private static final Map<String, ResourceLocation> TEXTURE_CACHE = new HashMap<>();

    /** 内层盔甲模型，护腿使用。 */
    private final HumanoidModel<LivingEntity> innerModel;

    /** 外层盔甲模型，头盔、胸甲与靴子使用。 */
    private final HumanoidModel<LivingEntity> outerModel;

    /** 纹饰图集，画纹饰时按材料与图案取 sprite。 */
    private final TextureAtlas trimsAtlas;

    public StaticArmorDrawing(HumanoidModel<LivingEntity> innerModel,
            HumanoidModel<LivingEntity> outerModel, TextureAtlas trimsAtlas) {
        this.innerModel = innerModel;
        this.outerModel = outerModel;
        this.trimsAtlas = trimsAtlas;
    }

    /**
     * @param slot 装备槽位
     * @return 该槽位对应的模型：护腿用内层，其余用外层
     */
    public HumanoidModel<LivingEntity> modelFor(EquipmentSlot slot) {
        return slot == EquipmentSlot.LEGS ? this.innerModel : this.outerModel;
    }

    /**
     * 按槽位设置模型的部件可见性：只保留该部位盔甲覆盖的部件。
     *
     * @param model 要调整的模型
     * @param slot  装备槽位
     */
    public static void showOnly(HumanoidModel<?> model, EquipmentSlot slot) {
        model.setAllVisible(false);

        switch (slot) {
            case HEAD -> {
                model.head.visible = true;
                model.hat.visible = true;
            }
            case CHEST -> {
                model.body.visible = true;
                model.rightArm.visible = true;
                model.leftArm.visible = true;
            }
            case LEGS -> {
                model.body.visible = true;
                model.rightLeg.visible = true;
                model.leftLeg.visible = true;
            }
            case FEET -> {
                model.rightLeg.visible = true;
                model.leftLeg.visible = true;
            }
            default -> {
            }
        }
    }

    public void draw(ItemStack stack, EquipmentSlot slot, @Nullable RegistryAccess registries,
            PoseStack matrices, MultiBufferSource vertexConsumers, int light) {
        showOnly(modelFor(slot), slot);

        drawParts(stack, slot, registries, matrices, vertexConsumers, light);
    }

    public void drawParts(ItemStack stack, EquipmentSlot slot, @Nullable RegistryAccess registries,
            PoseStack matrices, MultiBufferSource vertexConsumers, int light) {
        if (stack.isEmpty() || !(stack.getItem() instanceof ArmorItem armor) || armor.getEquipmentSlot() != slot) {
            return;
        }

        boolean innerLayer = slot == EquipmentSlot.LEGS;
        HumanoidModel<LivingEntity> model = modelFor(slot);

        // 皮革甲按原版画两层：先铺染色后的底色，再叠一层原图的覆盖层
        if (armor instanceof DyeableArmorItem dyeable) {
            int color = dyeable.getColor(stack);

            drawLayer(model, matrices, vertexConsumers, light, textureOf(armor, innerLayer, null),
                    (color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F);
            drawLayer(model, matrices, vertexConsumers, light, textureOf(armor, innerLayer, "overlay"),
                    1.0F, 1.0F, 1.0F);
        } else {
            drawLayer(model, matrices, vertexConsumers, light, textureOf(armor, innerLayer, null),
                    1.0F, 1.0F, 1.0F);
        }

        // 纹饰不是普通贴图，而是纹饰图集里的 sprite，按材料与图案取；
        // 纹饰记录存在物品 NBT 里、由数据包注册表定义，所以解析需要调用者给出注册表
        if (registries != null) {
            ArmorTrim.getTrim(registries, stack).ifPresent(trim ->
                    drawTrim(model, matrices, vertexConsumers, light, armor.getMaterial(), trim, innerLayer));
        }

        if (stack.hasFoil()) {
            model.renderToBuffer(matrices, vertexConsumers.getBuffer(RenderType.armorEntityGlint()),
                    light, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    /** 用一张贴图把模型按给定颜色画一遍。 */
    private static void drawLayer(HumanoidModel<LivingEntity> model, PoseStack matrices,
            MultiBufferSource vertexConsumers, int light, ResourceLocation texture,
            float red, float green, float blue) {
        VertexConsumer buffer = vertexConsumers.getBuffer(RenderType.armorCutoutNoCull(texture));
        model.renderToBuffer(matrices, buffer, light, OverlayTexture.NO_OVERLAY, red, green, blue, 1.0F);
    }

    /** 从纹饰图集取该材料与图案的 sprite，再把模型画一遍。 */
    private void drawTrim(HumanoidModel<LivingEntity> model, PoseStack matrices,
            MultiBufferSource vertexConsumers, int light, ArmorMaterial material, ArmorTrim trim,
            boolean innerLayer) {
        TextureAtlasSprite sprite = this.trimsAtlas.getSprite(
                innerLayer ? trim.innerTexture(material) : trim.outerTexture(material));
        VertexConsumer buffer = sprite.wrap(
                vertexConsumers.getBuffer(Sheets.armorTrimsSheet()));

        model.renderToBuffer(matrices, buffer, light, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * 按原版的命名规则算出一件盔甲某层的贴图。
     *
     * @param armor      防具物品
     * @param innerLayer 护腿使用第二层贴图
     * @param overlay    取覆盖层时传 {@code "overlay"}，否则传 {@code null}
     * @return 贴图编号
     */
    private static ResourceLocation textureOf(ArmorItem armor, boolean innerLayer, @Nullable String overlay) {
        String material = armor.getMaterial().getName();
        String suffix = "_layer_" + (innerLayer ? 2 : 1) + (overlay == null ? "" : "_" + overlay) + ".png";

        // 材质名带命名空间时（其它模组注册的盔甲材料），贴图也落在那个命名空间下
        int separator = material.indexOf(ResourceLocation.NAMESPACE_SEPARATOR);

        if (separator >= 0) {
            String namespace = material.substring(0, separator);
            String path = material.substring(separator + 1);

            return TEXTURE_CACHE.computeIfAbsent(
                    namespace + ":textures/models/armor/" + path + suffix, ResourceLocation::parse);
        }

        return TEXTURE_CACHE.computeIfAbsent("textures/models/armor/" + material + suffix, ResourceLocation::parse);
    }
}
