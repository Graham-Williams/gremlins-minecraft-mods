package com.grahamwilliams.gremlins.client;

import com.grahamwilliams.gremlins.Gremlins;
import net.fabricmc.api.ClientModInitializer;

/**
 * Client entry point. Scooter's trick poses are drawn by the client mixins
 * ({@code mixin.client}); this only exists so the client side has its own hook.
 * Nothing in the common code references this package, so a dedicated server never
 * loads it.
 */
public class GremlinsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Gremlins.LOGGER.info("[Gremlins] client initialized");
    }
}
