package com.ankh.client.render;

import com.ankh.entity.ResurrectionZombieEntity;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.EquipmentModelData;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.util.Identifier;

public class ResurrectionZombieRenderer
        extends BipedEntityRenderer<ResurrectionZombieEntity, PlayerEntityRenderState, PlayerEntityModel> {

    public ResurrectionZombieRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new PlayerEntityModel(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
        this.addFeature(new HeldItemFeatureRenderer<>(this));
        this.addFeature(new ArmorFeatureRenderer<>(
                this,
                EquipmentModelData.mapToEntityModel(
                        EntityModelLayers.PLAYER_EQUIPMENT, ctx.getEntityModels(), BipedEntityModel::new),
                ctx.getEquipmentRenderer()));
    }

    @Override
    public PlayerEntityRenderState createRenderState() {
        return new PlayerEntityRenderState();
    }

    @Override
    public void updateRenderState(ResurrectionZombieEntity entity, PlayerEntityRenderState state, float tickDelta) {
        super.updateRenderState(entity, state, tickDelta);
        state.skinTextures = OwnerSkin.resolveSkin(entity.getOwnerUuid().orElse(null), entity.getOwnerName());
        state.hatVisible = true;
        state.jacketVisible = true;
        state.leftSleeveVisible = true;
        state.rightSleeveVisible = true;
        state.leftPantsLegVisible = true;
        state.rightPantsLegVisible = true;
        state.capeVisible = false;
    }

    @Override
    public Identifier getTexture(PlayerEntityRenderState state) {
        return state.skinTextures != null
                ? state.skinTextures.body().texturePath()
                : DefaultSkinHelper.getTexture();
    }
}
