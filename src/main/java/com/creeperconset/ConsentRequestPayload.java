package com.creeperconset;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

@SuppressWarnings("all")
public record ConsentRequestPayload(@NotNull UUID creeperUuid) implements CustomPacketPayload {
    public static final Type<ConsentRequestPayload> TYPE = new Type<>(CreeperConsentMod.CONSENT_REQUEST_ID);

    public static final StreamCodec<RegistryFriendlyByteBuf, ConsentRequestPayload> CODEC = StreamCodec.of(
            (buf, value) -> buf.writeUUID(value.creeperUuid()),
            buf -> new ConsentRequestPayload(buf.readUUID())
    );

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}