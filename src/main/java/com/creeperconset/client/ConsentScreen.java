package com.creeperconset.client;

import com.creeperconset.CreeperConsentMod;
import com.creeperconset.ConsentResponsePayload;
import com.creeperconset.RouletteOutcome; 
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin; 
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.RenderPipelines;

import org.joml.Matrix3x2fStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

@SuppressWarnings("all")
public class ConsentScreen extends Screen {

    private static final Identifier WHEEL_TEXTURE = 
            Identifier.fromNamespaceAndPath(CreeperConsentMod.MOD_ID, "textures/gui/wheel_base.png");
    
    private static final Identifier SLIME_TEXTURE = Identifier.withDefaultNamespace("textures/item/slime_ball.png");
    private static final Identifier TNT_TEXTURE = Identifier.withDefaultNamespace("textures/block/tnt_side.png");
    private static final Identifier STICK_TEXTURE = Identifier.withDefaultNamespace("textures/item/stick.png");

    private final UUID creeperUuid;
    private final Random random = new Random();
    private final List<WheelSlice> slices = new ArrayList<>();

    private boolean isSpinning = false;
    private long spinStartTime = 0;
    private static final long SPIN_DURATION_MS = 5000;

    private float currentAngle = 0f;
    private float targetAngle = 0f;

    private RouletteOutcome chosenOutcome;
    private UUID chosenTarget = null;

    public ConsentScreen(UUID creeperUuid) {
        super(Component.literal("Creeper Roulette"));
        this.creeperUuid = creeperUuid;
    }

    @Override
    protected void init() {
        super.init();
        buildWheelSlices();

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        int radius = 110;

        this.addRenderableWidget(Button.builder(
                Component.literal("Spin the Wheel!"),
                button -> startSpinning()
        ).bounds(centerX - 75, centerY + radius + 20, 150, 20).build());
    }

    private void buildWheelSlices() {
        if (!slices.isEmpty()) {
            return;
        }

        slices.add(new WheelSlice(RouletteOutcome.SPARED, null));
        slices.add(new WheelSlice(RouletteOutcome.EXPLODE, null));

        if (this.minecraft != null && this.minecraft.getConnection() != null) {
            UUID myId = this.minecraft.player.getUUID();

            for (PlayerInfo player : this.minecraft.getConnection().getOnlinePlayers()) {
                if (!player.getProfile().id().equals(myId)) {
                    slices.add(new WheelSlice(RouletteOutcome.TELEPORT, player));
                }
            }
        }

        Collections.shuffle(slices);
    }

    private void startSpinning() {
        if (isSpinning) return;

        int winningIndex = random.nextInt(slices.size());
        WheelSlice winner = slices.get(winningIndex);

        this.chosenOutcome = winner.outcome;
        this.chosenTarget = winner.playerInfo != null ? winner.playerInfo.getProfile().id() : null;

        float degreesPerSlice = 360f / slices.size();
        float offset = degreesPerSlice / 2f; 
        this.targetAngle = (360f * 6) + (360f - (winningIndex * degreesPerSlice) - offset);

        this.spinStartTime = System.currentTimeMillis();
        this.isSpinning = true;
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0xC0101010);

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        int radius = 110; 

        if (isSpinning) {
            long elapsed = System.currentTimeMillis() - spinStartTime;
            if (elapsed >= SPIN_DURATION_MS) {
                currentAngle = targetAngle;
                finishSpin();
            } else {
                float t = (float) elapsed / SPIN_DURATION_MS;
                float easeOut = 1f - (float) Math.pow(1f - t, 3);
                currentAngle = targetAngle * easeOut;
            }
        }

        Matrix3x2fStack pose = graphics.pose();

        pose.pushMatrix();
        pose.translate(centerX, centerY);
        pose.rotate((float) Math.toRadians(currentAngle));

        graphics.blit(RenderPipelines.GUI_TEXTURED, WHEEL_TEXTURE, -radius, -radius, 0f, 0f, radius * 2, radius * 2, radius * 2, radius * 2);

        float degreesPerSlice = 360f / slices.size();

        for (int i = 0; i < slices.size(); i++) {
            pose.pushMatrix();

            float sliceStartAngle = i * degreesPerSlice;
            pose.rotate((float) Math.toRadians(sliceStartAngle));

          // FIXED: One single uniformly scaled BIG stick per division
            pose.pushMatrix();
            float innerGap = 15f; 
            float outerGap = 0f; 
            float stickNativeLength = 22.627f; 
            float stickTargetLength = radius - innerGap - outerGap; 
            
            float scale = stickTargetLength / stickNativeLength;
            float midPoint = innerGap + (stickTargetLength / 2f);
            
            // MATHEMATICAL FIX: The diagonal stick is naturally off-center by exactly 
            // ~3.0 pixels when scaled to this size. Shifting it right by 3.0 perfectly centers it!
            // (If it still looks a tiny bit off to your eyes, you can easily tweak this to 2.5f or 3.5f)
            float lateralOffset = -3f; 
            pose.translate(lateralOffset, -midPoint);
            
            pose.scale(scale, scale);
            pose.rotate((float) Math.toRadians(-45));
            
            graphics.blit(RenderPipelines.GUI_TEXTURED, STICK_TEXTURE, -8, -8, 0f, 0f, 16, 16, 16, 16);
            pose.popMatrix();

            pose.rotate((float) Math.toRadians(degreesPerSlice / 2f));
            pose.translate(0, -radius * 0.70f);

            pose.rotate((float) Math.toRadians(-(currentAngle + sliceStartAngle + (degreesPerSlice / 2f))));

            WheelSlice slice = slices.get(i);
            
            if (slice.outcome == RouletteOutcome.SPARED) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, SLIME_TEXTURE, -8, -8, 0f, 0f, 16, 16, 16, 16);
            } else if (slice.outcome == RouletteOutcome.EXPLODE) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, TNT_TEXTURE, -8, -8, 0f, 0f, 16, 16, 16, 16);
            } else if (slice.outcome == RouletteOutcome.TELEPORT && slice.playerInfo != null) {
                PlayerSkin skin = slice.playerInfo.getSkin();
                Identifier skinId = skin.body().id(); 
                graphics.blit(RenderPipelines.GUI_TEXTURED, skinId, -8, -8, 8f, 8f, 16, 16, 8, 8, 64, 64);
                graphics.blit(RenderPipelines.GUI_TEXTURED, skinId, -8, -8, 40f, 8f, 16, 16, 8, 8, 64, 64);
            }

            pose.popMatrix();
        }
        pose.popMatrix();

        int topY = centerY - radius - 5;
        
        int triangleSize = 14; 
        for (int i = 0; i < triangleSize; i++) {
            int widthAtRow = triangleSize - i; 
            
            // FIX: Added "+ 1" to the left side. This forces the triangle to be an ODD number 
            // of pixels wide, guaranteeing a perfectly sharp 1-pixel point at the bottom!
            graphics.fill(
                centerX - widthAtRow + 1, 
                topY - triangleSize + i, 
                centerX + widthAtRow, 
                topY - triangleSize + i + 1, 
                0xFFFFD700 
            );
        }

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    private void finishSpin() {
        isSpinning = false;

        ConsentResponsePayload payload = new ConsentResponsePayload(this.creeperUuid, this.chosenOutcome, this.chosenTarget);
        ClientPlayNetworking.send(payload);

        CreeperConsentMod.LOGGER.info("Roulette landed on: {}", chosenOutcome);
        CreeperConsentMod.clearClientPendingCreeper(this.creeperUuid);

        if (this.minecraft != null) {
            this.minecraft.setScreen(null);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false; 
    }

    private static class WheelSlice {
        RouletteOutcome outcome;
        PlayerInfo playerInfo;

        WheelSlice(RouletteOutcome outcome, PlayerInfo playerInfo) {
            this.outcome = outcome;
            this.playerInfo = playerInfo;
        }
    }
}