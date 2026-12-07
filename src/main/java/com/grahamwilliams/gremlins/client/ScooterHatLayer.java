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
 * Draws Scooter's Santa hat ({@link ScooterHatModel}) on his puppy head while his synced
 * state says he wears it. Skipped for every other wolf, for the adult body, and while
 * he is invisible. It follows his head and, being drawn on the same pose stack as the
 * body, his trick poses.
 */
public class ScooterHatLayer extends RenderLayer<WolfRenderState, WolfModel> {
    public static final Identifier TEXTURE = Gremlins.id(ScooterHatSpec.TEXTURE_PATH);

    private final ScooterHatModel model = new ScooterHatModel(ScooterHatModel.createHatLayer().bakeRoot());

    public ScooterHatLayer(RenderLayerParent<WolfRenderState, WolfModel> renderer) {
        super(renderer);
    }

    /** True if the hat should be drawn for this render state. */
    public static boolean shouldDraw(WolfRenderState state) {
        return ScooterFurLayer.shouldDraw(state) && Boolean.TRUE.equals(state.getData(ScooterPose.HAT));
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector submitNodeCollector, int lightCoords,
                       WolfRenderState state, float yRot, float xRot) {
        if (!shouldDraw(state)) {
            return;
        }
        submitNodeCollector.order(1).submitModel(model, state, poseStack, RenderTypes.entityCutout(TEXTURE),
                lightCoords, LivingEntityRenderer.getOverlayCoords(state, 0.0F), -1, null, state.outlineColor);
    }
}
