
package com.creeperconset;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@SuppressWarnings("all")
public class CreeperConsentMod implements ModInitializer, ClientModInitializer {
    public static final String MOD_ID = "creeperconset";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @NotNull
    public static final Identifier CONSENT_REQUEST_ID = Identifier.fromNamespaceAndPath(MOD_ID, "consent_request");
    @NotNull
    public static final Identifier CONSENT_RESPONSE_ID = Identifier.fromNamespaceAndPath(MOD_ID, "consent_response");

    // Tracks multiple creepers assigned to a single player's ongoing roulette
    private static final Map<UUID, List<Creeper>> pendingCreepersByPlayer = new ConcurrentHashMap<>();
    private static final Set<UUID> requestedCreepers = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> playersInRoulette = ConcurrentHashMap.newKeySet();
    
    private static final Set<UUID> clientHandledCreepers = ConcurrentHashMap.newKeySet();
    private static UUID clientPendingCreeperUuid = null;

    @Override
    public void onInitialize() {
        LOGGER.info("Creeper Roulette Mod initialized (Server)");

        PayloadTypeRegistry.serverboundPlay().register(ConsentResponsePayload.TYPE, ConsentResponsePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ConsentRequestPayload.TYPE, ConsentRequestPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(ConsentResponsePayload.TYPE, (payload, context) -> {
            context.server().execute(() -> {
                handleConsentResponse(payload.creeperUuid(), payload.outcome(), payload.targetUuid(), context.player(),
                        context.server());
            });
        });

        // 1. Give players invulnerability while the roulette screen is open
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer player) {
                if (playersInRoulette.contains(player.getUUID())) {
                    return false; // Cancel damage event
                }
            }
            return true;
        });

        // Ensure creepers don't stay frozen forever if the player forcefully disconnects during the roulette
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID playerUuid = handler.player.getUUID();
            playersInRoulette.remove(playerUuid);
            
            List<Creeper> creepers = pendingCreepersByPlayer.remove(playerUuid);
            if (creepers != null) {
                for (Creeper c : creepers) {
                    requestedCreepers.remove(c.getUUID());
                    if (!c.isRemoved()) {
                        c.discard();
                    }
                }
            }
        });
    }

    @Override
    public void onInitializeClient() {
        LOGGER.info("Creeper Roulette Mod initialized (Client)");
        CreeperConsentModClient.registerClientNetworking();
    }

    public static void requestConsent(@NotNull Creeper creeper, @NotNull ServerPlayer player) {
        UUID creeperUuid = creeper.getUUID();
        UUID playerUuid = player.getUUID();

        // Check so we don't handle a singular creeper multiple times
        if (!requestedCreepers.add(creeperUuid)) {
            return;
        }

        // Add this creeper to the player's personal queue
        pendingCreepersByPlayer.computeIfAbsent(playerUuid, k -> new CopyOnWriteArrayList<>()).add(creeper);

        // If this returns true, the player isn't in a roulette currently, so we'll trigger one!
        if (playersInRoulette.add(playerUuid)) {
            ConsentRequestPayload payload = new ConsentRequestPayload(creeperUuid);
            ServerPlayNetworking.send(player, payload);
            LOGGER.info("Sent roulette request to player {} for creeper {}", player.getName().getString(), creeperUuid);
        } else {
            // Screen is already open, the creeper was just added to their queue to wait in the background.
            LOGGER.info("Player {} is already in roulette, added creeper {} to their queue", player.getName().getString(), creeperUuid);
        }
    }

    private static void handleConsentResponse(UUID creeperUuid, RouletteOutcome outcome, UUID targetUuid, ServerPlayer player, MinecraftServer server) {
        UUID playerUuid = player.getUUID();
        playersInRoulette.remove(playerUuid); // Remove Invincibility

        // Pull the entire list of creepers that have crowded around the player
        List<Creeper> creepers = pendingCreepersByPlayer.remove(playerUuid);
        if (creepers == null || creepers.isEmpty()) {
            return;
        }

        LOGGER.info("Player {}'s roulette landed on: {}", player.getName().getString(), outcome.name());

        switch (outcome) {
            case SPARED -> {
                LOGGER.info("Outcome: SPARED. All {} creepers discarded.", creepers.size());
                for (Creeper c : creepers) {
                    requestedCreepers.remove(c.getUUID());
                    if (!c.isRemoved()) c.discard(); // Make all of them disappear
                }
            }
            case EXPLODE -> {
                LOGGER.info("Outcome: EXPLODE. All {} creepers detonating.", creepers.size());
                for (Creeper c : creepers) {
                    requestedCreepers.remove(c.getUUID());
                    if (!c.isRemoved()) {
                        c.level().explode(
                                c,
                                c.getX(),
                                c.getY(),
                                c.getZ(),
                                3.0f,
                                Level.ExplosionInteraction.MOB
                        );
                        c.discard();
                    }
                }
            }
            case TELEPORT -> {
                if (targetUuid != null) {
                    ServerPlayer victim = server.getPlayerList().getPlayer(targetUuid);
                    boolean first = true;
                    
                    for (Creeper c : creepers) {
                        requestedCreepers.remove(c.getUUID());
                        if (c.isRemoved()) continue;
                        
                        // Teleport the FIRST creeper in the queue and then explode it.
                        if (first && victim != null && victim.level().equals(c.level())) {
                            LOGGER.info("Outcome: TELEPORT. Victim: {}", victim.getName().getString());
                            c.teleportTo(victim.getX(), victim.getY(), victim.getZ());
                            c.level().explode(
                                    c,
                                    victim.getX(),
                                    victim.getY(),
                                    victim.getZ(),
                                    3.0f,
                                    Level.ExplosionInteraction.MOB
                            );
                            first = false;
                        } else if (first) {
                            LOGGER.info("Victim disconnected or changed dimensions! Defaulting to EXPLODE at original location.");
                            c.level().explode(
                                    c,
                                    c.getX(),
                                    c.getY(),
                                    c.getZ(),
                                    3.0f,
                                    Level.ExplosionInteraction.MOB
                            );
                            first = false;
                        }
                        
                        // All creepers call discard().
                        // The first vanished into an explosion above, and any excess creepers quietly vanish (disappear)!
                        c.discard();
                    }
                } else {
                    LOGGER.warn("Teleport outcome received but no target UUID provided! Discarding all.");
                    for (Creeper c : creepers) {
                        requestedCreepers.remove(c.getUUID());
                        if (!c.isRemoved()) c.discard();
                    }
                }
            }
        }
    }

    public static boolean setClientPendingCreeper(UUID creeperUuid) {
        if (!clientHandledCreepers.add(creeperUuid)) {
            return false;
        }
        clientPendingCreeperUuid = creeperUuid;
        return true;
    }

    public static UUID getClientPendingCreeperUuid() {
        return clientPendingCreeperUuid;
    }

    public static void clearClientPendingCreeper(UUID creeperUuid) {
        if (clientPendingCreeperUuid != null && clientPendingCreeperUuid.equals(creeperUuid)) {
            clientPendingCreeperUuid = null;
        }
        clientHandledCreepers.remove(creeperUuid);
    }
}
