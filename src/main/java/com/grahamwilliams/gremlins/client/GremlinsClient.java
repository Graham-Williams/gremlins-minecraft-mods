package com.grahamwilliams.gremlins.client;

import com.grahamwilliams.gremlins.Gremlins;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.renderer.entity.WolfRenderer;

/**
 * Client entry point. Scooter's trick poses are drawn by the client mixins
 * ({@code mixin.client}); his long hair and his Santa hat are render layers registered
 * here.
 * Nothing in the common code references this package, so a dedicated server never
 * loads it.
 */
public class GremlinsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // Scooter's long hair and hat: layers on the wolf renderer that draw only for him.
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
            if (renderer instanceof WolfRenderer wolfRenderer) {
                helper.register(new ScooterFurLayer(wolfRenderer));
                helper.register(new ScooterHatLayer(wolfRenderer));
            }
        });
        Gremlins.LOGGER.info("[Gremlins] client initialized");
    }
}
