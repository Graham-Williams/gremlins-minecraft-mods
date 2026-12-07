package com.grahamwilliams.gremlins.client;

import java.util.List;

/**
 * Every number of Scooter's Santa hat, in one place: the cuboids, where each sits in the
 * texture, and the texture itself. {@link ScooterHatModel} builds the model from this
 * and nothing else, so the design can be changed here alone.
 *
 * <p>The cuboids are in the baby wolf's head part's own space (26.3
 * {@code BabyWolfModel}: head pivot 0, 18.25, -4; head box -2.99, -3.25, -3, size
 * 6 x 5 x 5; ears on top of it reaching y -5.25). Units are model pixels, y is down and
 * -z is towards his nose. The hat sits on top of his head and covers his ears.
 */
public final class ScooterHatSpec {
    private ScooterHatSpec() {
    }

    /** Texture path under the mod's namespace (a neutral name: see CLAUDE.md). */
    public static final String TEXTURE_PATH = "textures/entity/wolf/wheaten_hat_baby.png";
    public static final int TEXTURE_WIDTH = 64;
    public static final int TEXTURE_HEIGHT = 16;

    /**
     * One cuboid of the hat.
     *
     * @param name what it is (for readers; not a model part name)
     * @param x    least x
     * @param y    least y (its top: y is down)
     * @param z    least z (its front)
     * @param u    texture offset of its box layout: the layout is {@code 2 * (depth + width)}
     *             wide and {@code depth + height} tall, and the texture is one flat,
     *             lightly shaded colour over at least that area
     */
    public record Cuboid(String name, float x, float y, float z, float width, float height, float depth, int u, int v) {
    }

    public static final List<Cuboid> CUBOIDS = List.of(
            new Cuboid("brim (white)", -3.35F, -4.3F, -3.35F, 6.7F, 1.3F, 5.7F, 0, 0),
            new Cuboid("tier 1 (red)", -3.1F, -5.7F, -2.9F, 6.2F, 1.5F, 4.9F, 26, 0),
            new Cuboid("tier 2 (red)", -2.1F, -7.0F, -1.7F, 4.4F, 1.4F, 3.7F, 0, 8),
            new Cuboid("tier 3 (red)", -0.6F, -8.0F, -0.4F, 2.8F, 1.1F, 2.6F, 50, 0),
            new Cuboid("drooping tip (dark red)", 1.5F, -7.6F, 0.4F, 1.8F, 1.8F, 1.8F, 18, 8),
            new Cuboid("pom-pom (white)", 2.7F, -6.4F, 0.6F, 1.9F, 1.9F, 1.9F, 27, 8));
}
