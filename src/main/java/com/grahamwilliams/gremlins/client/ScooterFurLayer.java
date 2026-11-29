package com.grahamwilliams.gremlins.client;

import com.grahamwilliams.gremlins.Gremlins;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.animal.wolf.WolfModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/**
 * Draws Scooter's long hair ({@link ScooterFurModel}) over his puppy body. Translucent,
 * because the bangs over his eyes are partly see-through. Skipped for every other wolf,
 * for the adult body, and while he is invisible.
 */
public class ScooterFurLayer extends RenderLayer<WolfRenderState, WolfModel> {
    public static final Identifier TEXTURE = Gremlins.id("textures/entity/wolf/wheaten_fur_baby.png");

    private final ScooterFurModel model = new ScooterFurModel(ScooterFurModel.createFurLayer().bakeRoot());

    public ScooterFurLayer(RenderLayerParent<WolfRenderState, WolfModel> renderer) {
        super(renderer);
    }

    /** True if the hair should be drawn for this render state. */
    public static boolean shouldDraw(WolfRenderState state) {
        return Boolean.TRUE.equals(state.getData(ScooterPose.IS_SCOOTER)) && state.isBaby && !state.isInvisible;
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector submitNodeCollector, int lightCoords,
                       WolfRenderState state, float yRot, float xRot) {
        if (!shouldDraw(state)) {
            return;
        }
        submitNodeCollector.order(1).submitModel(model, state, poseStack, RenderTypes.entityTranslucent(TEXTURE),
                lightCoords, LivingEntityRenderer.getOverlayCoords(state, 0.0F), -1, null, state.outlineColor);
    }
}
