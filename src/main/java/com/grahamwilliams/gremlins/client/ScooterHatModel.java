package com.grahamwilliams.gremlins.client;

import net.minecraft.client.model.animal.wolf.BabyWolfModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * Scooter's Santa hat for the puppy body: the cuboids of {@link ScooterHatSpec}, all on
 * the head part.
 *
 * <p>Like {@link ScooterFurModel} it is a {@link BabyWolfModel} whose parts have the
 * same names and pivots as vanilla's 26.3 baby wolf, so the inherited {@code setupAnim}
 * turns the hat with his head. Every part but the head is empty.
 */
public class ScooterHatModel extends BabyWolfModel {
    public ScooterHatModel(ModelPart root) {
        super(root);
    }

    public static LayerDefinition createHatLayer() {
        CubeListBuilder head = CubeListBuilder.create();
        for (ScooterHatSpec.Cuboid cuboid : ScooterHatSpec.CUBOIDS) {
            head.texOffs(cuboid.u(), cuboid.v()).addBox(cuboid.x(), cuboid.y(), cuboid.z(),
                    cuboid.width(), cuboid.height(), cuboid.depth());
        }

        // Part names and poses copied from BabyWolfModel.createBodyLayer (26.3).
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("head", head, PartPose.offset(0.0F, 18.25F, -4.0F));
        root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.offset(0.0F, 19.0F, 0.0F));
        root.addOrReplaceChild("right_hind_leg", CubeListBuilder.create(), PartPose.offset(-1.5F, 21.0F, 3.0F));
        root.addOrReplaceChild("left_hind_leg", CubeListBuilder.create(), PartPose.offset(1.5F, 21.0F, 3.0F));
        root.addOrReplaceChild("right_front_leg", CubeListBuilder.create(), PartPose.offset(-1.5F, 21.0F, -3.0F));
        root.addOrReplaceChild("left_front_leg", CubeListBuilder.create(), PartPose.offset(1.5F, 21.0F, -3.0F));
        PartDefinition tail = root.addOrReplaceChild(
                "tail", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, 19.0F, 3.0F, -0.5236F, 0.0F, 0.0F));
        tail.addOrReplaceChild("tail_r1", CubeListBuilder.create(),
                PartPose.offsetAndRotation(0.0F, -0.6F, 0.2F, -3.1F, 0.0F, 0.0F));
        return LayerDefinition.create(mesh, ScooterHatSpec.TEXTURE_WIDTH, ScooterHatSpec.TEXTURE_HEIGHT);
    }
}
