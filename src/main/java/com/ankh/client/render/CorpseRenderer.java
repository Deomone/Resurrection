package com.ankh.client.render;

import com.ankh.entity.CorpseEntity;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.EntityPose;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;

public class CorpseRenderer
        extends LivingEntityRenderer<CorpseEntity, PlayerEntityRenderState, PlayerEntityModel> {

    public CorpseRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new PlayerEntityModel(ctx.getPart(EntityModelLayers.PLAYER), false), 0.0f);
    }

    @Override
    public PlayerEntityRenderState createRenderState() {
        return new PlayerEntityRenderState();
    }

    @Override
    public void updateRenderState(CorpseEntity entity, PlayerEntityRenderState state, float tickDelta) {
        super.updateRenderState(entity, state, tickDelta);
        state.skinTextures = OwnerSkin.resolveSkin(entity.getOwnerUuid().orElse(null), entity.getOwnerName());

        state.hatVisible = true;
        state.jacketVisible = true;
        state.leftSleeveVisible = true;
        state.rightSleeveVisible = true;
        state.leftPantsLegVisible = true;
        state.rightPantsLegVisible = true;
        state.capeVisible = false;

        state.pose = EntityPose.SLEEPING;
        state.sleepingDirection = Direction.NORTH;

        state.limbSwingAmplitude = 0.0f;
        state.limbSwingAnimationProgress = 0.0f;
        state.age = 0.0f;
        state.pitch = 0.0f;
        state.relativeHeadYaw = 0.0f;
        state.bodyYaw = 0.0f;

        state.mainArm = Arm.RIGHT;
        state.rightArmPose = BipedEntityModel.ArmPose.EMPTY;
        state.leftArmPose = BipedEntityModel.ArmPose.EMPTY;

        state.nameLabelPos = null;
        state.displayName = null;
    }

    @Override
    public Identifier getTexture(PlayerEntityRenderState state) {
        return state.skinTextures != null
                ? state.skinTextures.body().texturePath()
                : DefaultSkinHelper.getTexture();
    }
}
