package com.creeperconset;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

@SuppressWarnings("all")
public record ConsentResponsePayload(
        @NotNull UUID creeperUuid, 
        @NotNull RouletteOutcome outcome, 
        @Nullable UUID targetUuid
) implements CustomPacketPayload {
    
    public static final Type<ConsentResponsePayload> TYPE = new Type<>(CreeperConsentMod.CONSENT_RESPONSE_ID);

    public static final StreamCodec<RegistryFriendlyByteBuf, ConsentResponsePayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeUUID(value.creeperUuid());
                buf.writeEnum(value.outcome());
                
                // Write true if there is a target UUID, followed by the UUID itself
                buf.writeBoolean(value.targetUuid() != null);
                if (value.targetUuid() != null) {
                    buf.writeUUID(value.targetUuid());
                }
            },
            buf -> {
                UUID creeperUuid = buf.readUUID();
                RouletteOutcome outcome = buf.readEnum(RouletteOutcome.class);
                
                // Read the boolean. If true, read the UUID, otherwise null.
                UUID targetUuid = buf.readBoolean() ? buf.readUUID() : null;
                
                return new ConsentResponsePayload(creeperUuid, outcome, targetUuid);
            }
    );

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}