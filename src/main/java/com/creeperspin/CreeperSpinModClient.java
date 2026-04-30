package com.creeperspin;

import com.creeperspin.client.ConsentScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

@SuppressWarnings("all")
@Environment(EnvType.CLIENT)
public class CreeperSpinModClient implements ClientModInitializer { // <-- Fixed Class Name & Added implements ClientModInitializer

    @Override
    public void onInitializeClient() {
        CreeperSpinMod.LOGGER.info("Creeper Roulette Mod initialized (Client)");

        ClientPlayNetworking.registerGlobalReceiver(ConsentRequestPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                // Fixed reference to point to CreeperSpinMod instead of CreeperConsentMod
                if (CreeperSpinMod.setClientPendingCreeper(payload.creeperUuid())) {
                    context.client().setScreen(new ConsentScreen(payload.creeperUuid()));
                }
            });
        });
    }
}