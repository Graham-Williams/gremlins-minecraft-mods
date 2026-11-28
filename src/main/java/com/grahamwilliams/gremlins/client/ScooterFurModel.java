package com.grahamwilliams.gremlins.client;

import net.minecraft.client.model.animal.wolf.BabyWolfModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * Scooter's long hair for the puppy body: thin, zero-thickness planes hanging off the
 * baby wolf's head, body, legs and tail, textured with {@code scooter_fur_baby.png}
 * (64x64, partly see-through).
 *
 * <p>It is a {@link BabyWolfModel} whose parts have exactly the same names and pivots
 * as vanilla's 26.3 baby wolf, so the inherited {@code setupAnim} poses the hair the same
 * way it poses the body: walking, sitting, head turns, tail wag. Only the cuboids
 * differ.
 *
 * <p>The planes come from the approved preview's {@code fur.json} ("baby" set): each is
 * {@code [x, y, z, w, h, d]} in model units (y down) with one of w or d zero, plus a
 * texture offset, in the standard cube UV layout.
 */
public class ScooterFurModel extends BabyWolfModel {
    public ScooterFurModel(ModelPart root) {
        super(root);
    }

    public static LayerDefinition createFurLayer() {
        CubeListBuilder head = CubeListBuilder.create();
        CubeListBuilder body = CubeListBuilder.create();
        CubeListBuilder rightHindLeg = CubeListBuilder.create();
        CubeListBuilder leftHindLeg = CubeListBuilder.create();
        CubeListBuilder rightFrontLeg = CubeListBuilder.create();
        CubeListBuilder leftFrontLeg = CubeListBuilder.create();
        CubeListBuilder tailR1 = CubeListBuilder.create();

        head.texOffs(0, 0).addBox(-3.5F, -3.7F, -3.15F, 7.0F, 4.0F, 0.0F);
        head.texOffs(14, 0).addBox(-3.0F, -3.5F, -3.5F, 6.0F, 3.0F, 0.0F);
        head.texOffs(26, 0).addBox(-3.2F, 0.0F, -3.0F, 0.0F, 2.0F, 5.0F);
        head.texOffs(36, 0).addBox(3.2F, 0.0F, -3.0F, 0.0F, 2.0F, 5.0F);
        head.texOffs(46, 0).addBox(-2.0F, 1.2F, -5.2F, 4.0F, 2.0F, 0.0F);
        head.texOffs(54, 0).addBox(-1.7F, 1.0F, -5.0F, 0.0F, 2.0F, 2.0F);
        head.texOffs(58, 0).addBox(1.7F, 1.0F, -5.0F, 0.0F, 2.0F, 2.0F);
        body.texOffs(0, 7).addBox(-3.3F, 1.0F, -4.0F, 0.0F, 2.0F, 8.0F);
        body.texOffs(16, 7).addBox(3.3F, 1.0F, -4.0F, 0.0F, 2.0F, 8.0F);
        body.texOffs(32, 7).addBox(-3.0F, 0.5F, -4.3F, 6.0F, 3.0F, 0.0F);
        rightHindLeg.texOffs(44, 7).addBox(-1.0F, 0.5F, 1.3F, 2.0F, 2.0F, 0.0F);
        leftHindLeg.texOffs(48, 7).addBox(-1.0F, 0.5F, 1.3F, 2.0F, 2.0F, 0.0F);
        rightFrontLeg.texOffs(52, 7).addBox(-1.0F, 0.5F, 1.3F, 2.0F, 2.0F, 0.0F);
        leftFrontLeg.texOffs(56, 7).addBox(-1.0F, 0.5F, 1.3F, 2.0F, 2.0F, 0.0F);
        tailR1.texOffs(0, 17).addBox(0.0F, -5.7F, -2.5F, 0.0F, 6.0F, 5.0F);

        // Part names and poses copied from BabyWolfModel.createBodyLayer (26.3).
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("head", head, PartPose.offset(0.0F, 18.25F, -4.0F));
        root.addOrReplaceChild("body", body, PartPose.offset(0.0F, 19.0F, 0.0F));
        root.addOrReplaceChild("right_hind_leg", rightHindLeg, PartPose.offset(-1.5F, 21.0F, 3.0F));
        root.addOrReplaceChild("left_hind_leg", leftHindLeg, PartPose.offset(1.5F, 21.0F, 3.0F));
        root.addOrReplaceChild("right_front_leg", rightFrontLeg, PartPose.offset(-1.5F, 21.0F, -3.0F));
        root.addOrReplaceChild("left_front_leg", leftFrontLeg, PartPose.offset(1.5F, 21.0F, -3.0F));
        PartDefinition tail = root.addOrReplaceChild(
                "tail", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, 19.0F, 3.0F, -0.5236F, 0.0F, 0.0F));
        tail.addOrReplaceChild("tail_r1", tailR1, PartPose.offsetAndRotation(0.0F, -0.6F, 0.2F, -3.1F, 0.0F, 0.0F));
        return LayerDefinition.create(mesh, 64, 64);
    }
}
