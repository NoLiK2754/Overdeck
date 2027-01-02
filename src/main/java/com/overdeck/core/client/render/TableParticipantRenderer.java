package com.overdeck.core.client.render;

import com.overdeck.core.client.TableBlockEntityRenderer;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.ui.BotNameLocalizer;
import com.overdeck.core.table.block.ChairBlock;
import com.overdeck.core.table.block.TableChairSlots;
import com.overdeck.core.registry.ModBlocks;
import com.overdeck.core.util.RimNameplateFormat;
import com.overdeck.core.util.TableSeatLayout;
import com.overdeck.core.util.TableTransformMath;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared client-side renderer for ghost chair hints, ghost bot villagers, translucent chairs,
 * in-hand opponent card fans, armrest card stacks, opaque 2-line billboard nametags,
 * and floating 3D emotes around the game table.
 */
public final class TableParticipantRenderer {
    public static final float GHOST_R = 0.65F;
    public static final float GHOST_G = 0.85F;
    public static final float GHOST_B = 1.00F;
    public static final float GHOST_A = 0.45F;
    public static final float HINT_CHAIR_A = 0.28F;
    public static final int GHOST_COLOR_ARGB = FastColor.ARGB32.color(
            Math.round(GHOST_A * 255.0F),
            Math.round(GHOST_R * 255.0F),
            Math.round(GHOST_G * 255.0F),
            Math.round(GHOST_B * 255.0F));
    public static final float CHAIR_HEIGHT_OFFSET = 0.08F;

    private static final long EMOTE_DURATION_NS = 2_800_000_000L;
    private static final ResourceLocation VILLAGER_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/villager/villager.png");

    private record EmoteKey(BlockPos tablePos, UUID senderUuid) {
    }

    private record Active3DEmote(int emoteId, long startNs) {
    }

    private static final Map<EmoteKey, Active3DEmote> ACTIVE_EMOTES = new ConcurrentHashMap<>();

    @Nullable
    private static VillagerModel<Villager> villagerModel;

    private TableParticipantRenderer() {
    }

    public static void clearAll() {
        ACTIVE_EMOTES.clear();
    }

    public static void onEmoteReceived(BlockPos tablePos, UUID senderUuid, int emoteId) {
        if (emoteId < 0 || emoteId >= CardRenderer.EMOTE_COUNT) {
            return;
        }
        long nowNs = System.nanoTime();
        if (ACTIVE_EMOTES.size() >= 16) {
            ACTIVE_EMOTES.entrySet().removeIf(e -> nowNs - e.getValue().startNs() >= EMOTE_DURATION_NS);
        }
        ACTIVE_EMOTES.put(new EmoteKey(tablePos.immutable(), senderUuid),
                new Active3DEmote(emoteId, nowNs));
    }

    public static void renderFloatingEmoteIfActive(BlockPos tablePos,
                                                   UUID senderUuid,
                                                   PoseStack poseStack,
                                                   MultiBufferSource bufferSource,
                                                   float localX,
                                                   float localY,
                                                   float localZ) {
        EmoteKey key = new EmoteKey(tablePos, senderUuid);
        Active3DEmote emote = ACTIVE_EMOTES.get(key);
        if (emote == null) {
            return;
        }
        long elapsedNs = System.nanoTime() - emote.startNs();
        if (elapsedNs < 0L || elapsedNs >= EMOTE_DURATION_NS) {
            ACTIVE_EMOTES.remove(key);
            return;
        }
        float p = elapsedNs / (float) EMOTE_DURATION_NS;
        boolean topDown = TableCameraManager.isTopDownActiveForTable(tablePos);
        boolean seatedPov = !topDown && TableCameraManager.isSeatedPovActiveForTable(tablePos);
        float alpha;
        float scale;
        float drawX;
        float drawY;
        float drawZ;

        if (topDown) {
            alpha = p < 0.15F ? (p / 0.15F) : (p > 0.68F ? (1.0F - (p - 0.68F) / 0.32F) : 1.0F);
            alpha = Mth.clamp(alpha, 0.0F, 1.0F);
            scale = p < 0.15F ? Mth.lerp(p / 0.15F, 0.22F, 0.50F) : 0.46F;

            double horiz = Math.hypot(localX, localZ);
            float ux = horiz > 1e-4 ? (float) (localX / horiz) : 0.0F;
            float uz = horiz > 1e-4 ? (float) (localZ / horiz) : 1.0F;
            float easeOut = 1.0F - (1.0F - p) * (1.0F - p);
            float radius = Mth.lerp(easeOut, 1.16F, 0.72F);
            drawX = ux * radius;
            drawZ = uz * radius;
            drawY = 0.14F + 0.16F * (float) Math.sin(Math.min(1.0F, p * 1.45F) * Math.PI * 0.5F);
        } else if (seatedPov) {
            // In seated lean-in 1P, float emotes cleanly above the sender's table rim so both
            // opponents across the table and the local player's own emotes stay fully in frame.
            alpha = p < 0.15F ? (p / 0.15F) : (p > 0.68F ? (1.0F - (p - 0.68F) / 0.32F) : 1.0F);
            alpha = Mth.clamp(alpha, 0.0F, 1.0F);
            scale = p < 0.15F ? Mth.lerp(p / 0.15F, 0.20F, 0.46F) : 0.43F;

            double horiz = Math.hypot(localX, localZ);
            float ux = horiz > 1e-4 ? (float) (localX / horiz) : 0.0F;
            float uz = horiz > 1e-4 ? (float) (localZ / horiz) : 1.0F;
            float easeOut = 1.0F - (1.0F - p) * (1.0F - p);
            float radius = Mth.lerp(easeOut, 1.24F, 0.88F);
            drawX = ux * radius;
            drawZ = uz * radius;
            drawY = 0.22F + 0.32F * easeOut;
        } else {
            alpha = p < 0.15F ? (p / 0.15F) : (p > 0.65F ? (1.0F - (p - 0.65F) / 0.35F) : 1.0F);
            alpha = Mth.clamp(alpha, 0.0F, 1.0F);
            scale = p < 0.15F ? Mth.lerp(p / 0.15F, 0.25F, 0.56F) : 0.52F;
            float liftY = p * 0.65F;
            drawX = localX;
            drawY = localY + liftY;
            drawZ = localZ;
        }

        int alphaByte = Math.round(alpha * 255.0F);
        if (alphaByte <= 4) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        poseStack.pushPose();
        poseStack.translate(drawX, drawY, drawZ);
        poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        poseStack.scale(scale, scale, scale);

        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(
                RenderType.entityTranslucent(CardRenderer.getEmoteTexture(emote.emoteId())));
        float hs = 0.5F;
        vc.addVertex(mat, -hs, hs, 0.0F).setColor(255, 255, 255, alphaByte).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(mat, -hs, -hs, 0.0F).setColor(255, 255, 255, alphaByte).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(mat, hs, -hs, 0.0F).setColor(255, 255, 255, alphaByte).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(mat, hs, hs, 0.0F).setColor(255, 255, 255, alphaByte).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        poseStack.popPose();
    }

    private static VillagerModel<Villager> getVillagerModel() {
        if (villagerModel == null) {
            ModelPart part = Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.VILLAGER);
            villagerModel = new VillagerModel<>(part);
            villagerModel.hatVisible(true);
            if (villagerModel.getHead().hasChild("hat")) {
                villagerModel.getHead().getChild("hat").visible = false;
            }
        }
        return villagerModel;
    }

    public static void renderGhostChairHints(Level level,
                                             BlockPos tablePos,
                                             PoseStack poseStack,
                                             MultiBufferSource bufferSource,
                                             int packedLight,
                                             int packedOverlay) {
        float floorY = -TableBlockEntityRenderer.TABLE_TOP_Y;
        for (TableChairSlots.Slot slot : TableChairSlots.getSlotsForTable(level, tablePos)) {
            BlockPos chairPos = TableChairSlots.slotPos(tablePos, slot);
            if (!(level.getBlockState(chairPos).getBlock() instanceof ChairBlock)) {
                renderGhostChair(poseStack, bufferSource,
                        slot.dx(), floorY, slot.dz(),
                        TableChairSlots.yawRadForFacing(slot.facing()),
                        HINT_CHAIR_A, packedLight, packedOverlay);
            }
        }
    }

    public static void renderGhostBotAndChair(Level level,
                                              BlockPos tablePos,
                                              float angleRad,
                                              PoseStack poseStack,
                                              MultiBufferSource bufferSource,
                                              int packedLight,
                                              int packedOverlay) {
        TableChairSlots.Slot slot = TableChairSlots.findClosestSlotToAngle(
                TableChairSlots.getSlotsForTable(level, tablePos), angleRad);
        renderGhostBotAndChair(level, tablePos, slot, poseStack, bufferSource, packedLight, packedOverlay);
    }

    public static void renderGhostBotAndChair(Level level,
                                              BlockPos tablePos,
                                              TableChairSlots.Slot slot,
                                              PoseStack poseStack,
                                              MultiBufferSource bufferSource,
                                              int packedLight,
                                              int packedOverlay) {
        if (slot == null) {
            return;
        }
        float bx = slot.dx();
        float bz = slot.dz();
        float yawRad = TableChairSlots.yawRadForFacing(slot.facing());
        float floorY = -TableBlockEntityRenderer.TABLE_TOP_Y;

        BlockPos chairPos = TableChairSlots.slotPos(tablePos, slot);
        BlockState chairState = level.getBlockState(chairPos);
        boolean needGhostChair = !(chairState.getBlock() instanceof ChairBlock);
        if (needGhostChair) {
            renderGhostChair(poseStack, bufferSource, bx, floorY, bz, yawRad, GHOST_A, packedLight, packedOverlay);
        }

        poseStack.pushPose();
        poseStack.translate(bx, floorY + 0.04F + CHAIR_HEIGHT_OFFSET, bz);
        poseStack.mulPose(Axis.YP.rotation(yawRad));
        poseStack.scale(-0.9375F, -0.9375F, 0.9375F);
        poseStack.translate(0.0F, -1.501F, 0.0F);

        VillagerModel<Villager> model = getVillagerModel();
        model.getHead().visible = true;
        model.riding = true;
        model.setupAnim(null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        poseSeatedLegs(model.root());

        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(VILLAGER_TEXTURE));
        model.renderToBuffer(poseStack, vc, packedLight, OverlayTexture.NO_OVERLAY, GHOST_COLOR_ARGB);
        poseStack.popPose();
    }

    private static void poseSeatedLegs(ModelPart root) {
        if (root.hasChild("right_leg")) {
            ModelPart rightLeg = root.getChild("right_leg");
            rightLeg.xRot = -1.4137167F;
            rightLeg.yRot = 0.31415927F;
            rightLeg.zRot = 0.07853982F;
        }
        if (root.hasChild("left_leg")) {
            ModelPart leftLeg = root.getChild("left_leg");
            leftLeg.xRot = -1.4137167F;
            leftLeg.yRot = -0.31415927F;
            leftLeg.zRot = -0.07853982F;
        }
    }

    private static final Direction[] DIRECTIONS = Direction.values();

    private static void renderGhostChair(PoseStack poseStack,
                                         MultiBufferSource bufferSource,
                                         float bx,
                                         float floorY,
                                         float bz,
                                         float yawRad,
                                         float alpha,
                                         int packedLight,
                                         int packedOverlay) {
        BlockState chairState = ModBlocks.CARD_CHAIR.get()
                .defaultBlockState()
                .setValue(ChairBlock.FACING, Direction.NORTH)
                .setValue(ChairBlock.GHOST_OCCUPIED, false);
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(chairState);
        VertexConsumer chairVc = bufferSource.getBuffer(RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS));
        RandomSource rand = RandomSource.create(42L);

        poseStack.pushPose();
        poseStack.translate(bx, floorY, bz);
        poseStack.mulPose(Axis.YP.rotation(yawRad));
        poseStack.translate(-0.5F, 0.0F, -0.5F);

        emitQuads(chairVc, poseStack.last(), model.getQuads(chairState, null, rand, ModelData.EMPTY, null),
                alpha, packedLight, packedOverlay);
        for (Direction dir : DIRECTIONS) {
            emitQuads(chairVc, poseStack.last(), model.getQuads(chairState, dir, rand, ModelData.EMPTY, null),
                    alpha, packedLight, packedOverlay);
        }

        poseStack.popPose();
    }

    private static void emitQuads(VertexConsumer vc,
                                  PoseStack.Pose pose,
                                  List<BakedQuad> quads,
                                  float alpha,
                                  int packedLight,
                                  int packedOverlay) {
        for (BakedQuad quad : quads) {
            vc.putBulkData(pose, quad, GHOST_R, GHOST_G, GHOST_B, alpha, packedLight, packedOverlay);
        }
    }

    public static void renderHandFanInHands(PoseStack poseStack,
                                            MultiBufferSource bufferSource,
                                            int packedLight,
                                            int cardCount) {
        renderHandFanInHands(null, -1, poseStack, bufferSource, packedLight, cardCount, 0L);
    }

    private static final int MAX_FAN_CARDS = 52;
    private static final float[] FAN_X = new float[MAX_FAN_CARDS];
    private static final float[] FAN_Y = new float[MAX_FAN_CARDS];
    private static final float[] FAN_Z = new float[MAX_FAN_CARDS];
    private static final float[] FAN_ROT_Z = new float[MAX_FAN_CARDS];
    private static final float[] FAN_TILT_X = new float[MAX_FAN_CARDS];
    private static final float[] FAN_W = new float[MAX_FAN_CARDS];
    private static final float[] FAN_H = new float[MAX_FAN_CARDS];

    public static void renderHandFanInHands(@Nullable BlockPos tablePos,
                                            int seatIndex,
                                            PoseStack poseStack,
                                            MultiBufferSource bufferSource,
                                            int packedLight,
                                            int cardCount,
                                            long nowNs) {
        int limit = Math.min(MAX_FAN_CARDS, cardCount);
        if (limit <= 0) {
            return;
        }
        float miniW = 0.16F;
        float miniH = 0.23F;
        float baseScale = 0.64F;
        float shuffleP = (tablePos != null && seatIndex >= 0 && nowNs > 0L)
                ? TableVisualSyncState.getHandShuffleProgress(tablePos, seatIndex, nowNs)
                : -1.0F;
        int remoteHovered = (tablePos != null && seatIndex >= 0 && shuffleP < 0.0F)
                ? TableVisualSyncState.getRemoteHoveredIndex(tablePos, seatIndex)
                : -1;

        for (int c = 0; c < limit; c++) {
            float lift = 0.0F;
            float frontPop = 0.0F;
            float spread = 0.0F;
            float hoverScale = 1.0F;
            float extraYaw = 0.0F;
            if (shuffleP >= 0.0F) {
                float splitEnv = (float) Math.sin(shuffleP * Math.PI);
                float riffle = (float) Math.sin(shuffleP * Math.PI * 6.0F);
                float side = (c % 2 == 0) ? -1.0F : 1.0F;
                spread = side * 0.12F * splitEnv * (0.45F + 0.55F * Math.abs(riffle));
                lift = Math.abs(riffle) * 0.045F * splitEnv;
                extraYaw = side * 12.0F * splitEnv;
            } else if (tablePos != null && seatIndex >= 0 && nowNs > 0L) {
                lift = TableVisualSyncState.getSmoothHoverLift(tablePos, seatIndex, c, limit, nowNs);
                spread = TableVisualSyncState.getSmoothHoverSpread(tablePos, seatIndex, c);
                if (c == remoteHovered) {
                    frontPop = 0.032F;
                    hoverScale = 1.12F;
                }
            }

            HandFanLayout.CardPose pose = HandFanLayout.computeCardPose(
                    c, limit, miniH,
                    0.0F, 0.0F, 0.0F,
                    180.0F, 76.0F, baseScale,
                    0.0F, lift, frontPop, spread, hoverScale);
            FAN_X[c] = pose.x() * 0.55F;
            FAN_Y[c] = pose.y() * 0.55F;
            FAN_Z[c] = pose.z() * 0.55F;
            FAN_ROT_Z[c] = (pose.yawDeg() - 180.0F) + extraYaw;
            FAN_TILT_X[c] = pose.tiltXDeg();
            FAN_W[c] = miniW * (pose.scale() / baseScale);
            FAN_H[c] = miniH * (pose.scale() / baseScale);
        }

        // Pass 0: Optional single hovered-card halo
        if (remoteHovered >= 0 && remoteHovered < limit) {
            poseStack.pushPose();
            poseStack.translate(FAN_X[remoteHovered], FAN_Y[remoteHovered], FAN_Z[remoteHovered]);
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(FAN_ROT_Z[remoteHovered]));
            poseStack.mulPose(Axis.XP.rotationDegrees(FAN_TILT_X[remoteHovered]));
            poseStack.translate(0.0F, -0.0018F, 0.0F);
            TableBlockEntityRenderer.renderColoredQuad3D(poseStack, bufferSource,
                    FAN_W[remoteHovered] + 0.016F, FAN_H[remoteHovered] + 0.016F,
                    LightTexture.FULL_BRIGHT, 245, 212, 118, 175);
            poseStack.popPose();
        }

        DeckStyle style = DeckStyleRegistry.getActive();
        int cardLight = TableBlockEntityRenderer.boostCardLight(packedLight);
        float u0 = DeckStyle.atlasU0(DeckStyle.CARD_BACK_INDEX);
        float v0 = DeckStyle.atlasV0(DeckStyle.CARD_BACK_INDEX);
        float u1 = DeckStyle.atlasU1(DeckStyle.CARD_BACK_INDEX);
        float v1 = DeckStyle.atlasV1(DeckStyle.CARD_BACK_INDEX);
        int tr = style.tintR();
        int tg = style.tintG();
        int tb = style.tintB();

        // Pass 1: All card backs in a single atlas RenderType
        VertexConsumer cardVc = bufferSource.getBuffer(CardRenderTypes.cardCutout(style.atlasTexture()));
        for (int c = 0; c < limit; c++) {
            poseStack.pushPose();
            poseStack.translate(FAN_X[c], FAN_Y[c], FAN_Z[c]);
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(FAN_ROT_Z[c]));
            poseStack.mulPose(Axis.XP.rotationDegrees(FAN_TILT_X[c]));
            TableBlockEntityRenderer.emitFlatQuad(cardVc, poseStack.last().pose(),
                    FAN_W[c], FAN_H[c], u0, v0, u1, v1, tr, tg, tb, 255,
                    (c == remoteHovered) ? LightTexture.FULL_BRIGHT : cardLight);
            poseStack.popPose();
        }

        // Pass 2: All emissive backs in a single atlas RenderType (optional)
        ResourceLocation emissiveTex = style.atlasEmissiveTexture();
        if (emissiveTex != null) {
            VertexConsumer emVc = bufferSource.getBuffer(CardRenderTypes.cardEmissive(emissiveTex));
            for (int c = 0; c < limit; c++) {
                poseStack.pushPose();
                poseStack.translate(FAN_X[c], FAN_Y[c], FAN_Z[c]);
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
                poseStack.mulPose(Axis.ZP.rotationDegrees(FAN_ROT_Z[c]));
                poseStack.mulPose(Axis.XP.rotationDegrees(FAN_TILT_X[c]));
                poseStack.translate(0.0F, 0.0012F, 0.0F);
                TableBlockEntityRenderer.emitFlatQuad(emVc, poseStack.last().pose(),
                        FAN_W[c], FAN_H[c], u0, v0, u1, v1, 255, 255, 255, 255, LightTexture.FULL_BRIGHT);
                poseStack.popPose();
            }
        }
    }

    public static void renderArmrestCards(PoseStack poseStack,
                                          MultiBufferSource bufferSource,
                                          int packedLight,
                                          int cardCount) {
        int layers = Math.min(8, Math.max(1, cardCount));
        if (cardCount <= 0) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(0.36F, 0.0F, -0.05F);
        TableBlockEntityRenderer.renderCardStack(poseStack, bufferSource, packedLight,
                0.0F, 0.0F, 0.0F, 0.16F, 0.23F, layers, 0.0045F, -10.0F, 0.0F, null);
        poseStack.popPose();
    }

    public record BillboardNametag(
            @Nullable String topLine,
            int topColorArgb,
            @Nullable String bottomLine,
            int bottomColorArgb,
            float localX,
            float localY,
            float localZ
    ) {
    }

    /**
     * Renders a batch of overhead billboard nametags using 1 targeted {@code endBatch(textBackground)}
     * flush for all tags instead of flushing the entire scene or flushing once per player.
     */
    public static void renderBillboardNametagsBatch(PoseStack poseStack,
                                                    MultiBufferSource bufferSource,
                                                    List<BillboardNametag> tags) {
        if (tags == null || tags.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        var camRot = mc.getEntityRenderDispatcher().cameraOrientation();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        int n = tags.size();
        String[] lines1 = new String[n];
        String[] lines2 = new String[n];
        int[] widths1 = new int[n];
        int[] widths2 = new int[n];

        // Pass 1: All dark translucent nametag backgrounds
        VertexConsumer bgVc = bufferSource.getBuffer(RenderType.textBackground());
        for (int i = 0; i < n; i++) {
            BillboardNametag tag = tags.get(i);
            String l1 = tag.topLine() != null ? BotNameLocalizer.localize(tag.topLine()) : "";
            String l2 = tag.bottomLine() != null ? tag.bottomLine() : "";
            lines1[i] = l1;
            lines2[i] = l2;
            if (l1.isEmpty() && l2.isEmpty()) {
                continue;
            }
            int w1 = font.width(l1);
            int w2 = font.width(l2);
            widths1[i] = w1;
            widths2[i] = w2;
            float halfBoxW = (Math.max(w1, w2) + 8) * 0.5F;

            poseStack.pushPose();
            poseStack.translate(tag.localX(), tag.localY(), tag.localZ());
            poseStack.mulPose(camRot);
            poseStack.scale(0.020F, -0.020F, 0.020F);
            Matrix4f bgMat = poseStack.last().pose();
            bgVc.addVertex(bgMat, -halfBoxW, 10.0F, -0.5F).setColor(16, 16, 16, 216).setLight(LightTexture.FULL_BRIGHT);
            bgVc.addVertex(bgMat, halfBoxW, 10.0F, -0.5F).setColor(16, 16, 16, 216).setLight(LightTexture.FULL_BRIGHT);
            bgVc.addVertex(bgMat, halfBoxW, -12.0F, -0.5F).setColor(16, 16, 16, 216).setLight(LightTexture.FULL_BRIGHT);
            bgVc.addVertex(bgMat, -halfBoxW, -12.0F, -0.5F).setColor(16, 16, 16, 216).setLight(LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        }

        if (bufferSource instanceof MultiBufferSource.BufferSource bs) {
            bs.endBatch(RenderType.textBackground());
        }

        // Pass 2: All nametag text lines
        for (int i = 0; i < n; i++) {
            String l1 = lines1[i];
            String l2 = lines2[i];
            if (l1.isEmpty() && l2.isEmpty()) {
                continue;
            }
            BillboardNametag tag = tags.get(i);
            poseStack.pushPose();
            poseStack.translate(tag.localX(), tag.localY(), tag.localZ());
            poseStack.mulPose(camRot);
            poseStack.scale(0.020F, -0.020F, 0.020F);
            Matrix4f textMat = poseStack.last().pose();
            int opaqueTop = 0xFF000000 | (tag.topColorArgb() & 0x00FFFFFF);
            int opaqueBottom = 0xFF000000 | (tag.bottomColorArgb() & 0x00FFFFFF);
            if (!l1.isEmpty()) {
                font.drawInBatch(l1, -widths1[i] * 0.5F, -9.0F, opaqueTop, true,
                        textMat, bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            }
            if (!l2.isEmpty()) {
                font.drawInBatch(l2, -widths2[i] * 0.5F, 1.0F, opaqueBottom, true,
                        textMat, bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            }
            poseStack.popPose();
        }
    }

    public static void renderTwoLineBillboardNametag(PoseStack poseStack,
                                                     MultiBufferSource bufferSource,
                                                     @Nullable String topLine,
                                                     int topColorArgb,
                                                     @Nullable String bottomLine,
                                                     int bottomColorArgb,
                                                     float localX,
                                                     float localY,
                                                     float localZ) {
        if ((topLine == null || topLine.isEmpty()) && (bottomLine == null || bottomLine.isEmpty())) {
            return;
        }
        String line1 = topLine != null ? BotNameLocalizer.localize(topLine) : "";
        String line2 = bottomLine != null ? bottomLine : "";
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        poseStack.pushPose();
        poseStack.translate(localX, localY, localZ);
        poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        poseStack.scale(0.020F, -0.020F, 0.020F);

        int w1 = font.width(line1);
        int w2 = font.width(line2);
        float halfBoxW = (Math.max(w1, w2) + 8) * 0.5F;
        float topY = -12.0F;
        float bottomY = 10.0F;

        Matrix4f bgMat = poseStack.last().pose();
        VertexConsumer bgVc = bufferSource.getBuffer(RenderType.textBackground());
        bgVc.addVertex(bgMat, -halfBoxW, bottomY, -0.5F).setColor(16, 16, 16, 216).setLight(LightTexture.FULL_BRIGHT);
        bgVc.addVertex(bgMat, halfBoxW, bottomY, -0.5F).setColor(16, 16, 16, 216).setLight(LightTexture.FULL_BRIGHT);
        bgVc.addVertex(bgMat, halfBoxW, topY, -0.5F).setColor(16, 16, 16, 216).setLight(LightTexture.FULL_BRIGHT);
        bgVc.addVertex(bgMat, -halfBoxW, topY, -0.5F).setColor(16, 16, 16, 216).setLight(LightTexture.FULL_BRIGHT);

        if (bufferSource instanceof MultiBufferSource.BufferSource bs) {
            bs.endBatch(RenderType.textBackground());
        }

        Matrix4f textMat = poseStack.last().pose();
        int opaqueTop = 0xFF000000 | (topColorArgb & 0x00FFFFFF);
        int opaqueBottom = 0xFF000000 | (bottomColorArgb & 0x00FFFFFF);
        if (!line1.isEmpty()) {
            font.drawInBatch(line1, -w1 * 0.5F, -9.0F, opaqueTop, true,
                    textMat, bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }
        if (!line2.isEmpty()) {
            font.drawInBatch(line2, -w2 * 0.5F, 1.0F, opaqueBottom, true,
                    textMat, bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }
        poseStack.popPose();
    }

    /**
     * Renders a sleek, personally oriented salon nameplate seated flush on the wooden table rim
     * opposite the participant's chair: dark-walnut &amp; muted-brass bezel (bloom-safe under shaders),
     * compact glowing status pip, clean name, and a short 1-word status indicator.
     * Hidden for the local player in top-down mode where the 3D hand occupies the near edge.
     */
    public static void renderRimNameplate(PoseStack poseStack,
                                          MultiBufferSource bufferSource,
                                          @Nullable String rawName,
                                          @Nullable String statusLabel,
                                          int statusColorRgb,
                                          boolean isLocal,
                                          boolean isActiveTurn,
                                          TableChairSlots.Slot slot,
                                          float viewerAngleDeg,
                                          int packedLight) {
        renderRimNameplate(poseStack, bufferSource, rawName, statusLabel, statusColorRgb, -1,
                isLocal, isActiveTurn, slot, viewerAngleDeg, packedLight);
    }

    public static void renderRimNameplate(PoseStack poseStack,
                                          MultiBufferSource bufferSource,
                                          @Nullable String rawName,
                                          @Nullable String statusLabel,
                                          int statusColorRgb,
                                          int nameColorOverrideRgb,
                                          boolean isLocal,
                                          boolean isActiveTurn,
                                          TableChairSlots.Slot slot,
                                          float viewerAngleDeg,
                                          int packedLight) {
        if (isLocal && TableCameraManager.isTableCameraActive()) {
            return;
        }
        String pureName = RimNameplateFormat.stripBotPrefixOrSuffix(BotNameLocalizer.localize(rawName));
        if (pureName.isEmpty() || slot == null) {
            return;
        }
        TableSeatLayout.SeatVisualAnchors anchors = TableSeatLayout.computeSeatAnchors(slot.dx(), slot.dz());
        // Sit flush along the inner wooden rail strictly aligned to the player's physical chair
        float railTopY = 0.0620F;
        float rx = anchors.rimX();
        float rz = anchors.rimZ();
        float yawDeg = TableTransformMath.computeRimNameplateYawDegrees(slot.dx(), slot.dz(), viewerAngleDeg);

        Font font = Minecraft.getInstance().font;
        String sep = " • ";
        boolean hasStatus = statusLabel != null && !statusLabel.isBlank();
        String trimmedStatus = hasStatus ? statusLabel.trim() : "";

        int nameW = font.width(pureName);
        int sepW = hasStatus ? font.width(sep) : 0;
        int statusW = hasStatus ? font.width(trimmedStatus) : 0;
        int totalW = Math.max(1, nameW + sepW + statusW);
        float scale = Math.min(0.0145F, anchors.maxNameplateWidth() / totalW);

        float padX = 0.044F;
        float pipSize = 0.028F;
        float pipGap = 0.024F;
        float textBlockW = totalW * scale;
        float contentW = pipSize + pipGap + textBlockW;
        float plaqueW = contentW + padX * 2.0F;
        float plaqueH = 9.0F * scale + 0.036F;
        float borderThick = 0.0080F;
        float woodBezel = 0.0075F;

        int stR = (statusColorRgb >> 16) & 0xFF;
        int stG = (statusColorRgb >> 8) & 0xFF;
        int stB = statusColorRgb & 0xFF;
        float pulse = isActiveTurn
                ? (0.65F + 0.35F * (float) Math.sin(System.nanoTime() / 220_000_000.0))
                : 0.0F;

        int plaqueLight = TableBlockEntityRenderer.boostCardLight(packedLight);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        // Pass 1: Dark-walnut bezel, antique-brass frame, emerald-charcoal face, and compact status pip
        poseStack.pushPose();
        poseStack.translate(rx, railTopY, rz);
        poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));

        // Outer dark-walnut backing lip
        TableBlockEntityRenderer.renderOpaqueColoredQuad3D(
                poseStack, bufferSource,
                plaqueW + (borderThick + woodBezel) * 2.0F,
                plaqueH + (borderThick + woodBezel) * 2.0F,
                plaqueLight, 46, 28, 16);

        // Muted antique-brass frame (never blows out under bloom shaders)
        poseStack.translate(0.0F, 0.0003F, 0.0F);
        int br = isActiveTurn ? Math.round(188 + 18 * pulse) : (isLocal ? 172 : 146);
        int bg = isActiveTurn ? Math.round(150 + 16 * pulse) : (isLocal ? 140 : 114);
        int bb = isActiveTurn ? Math.round(70 + 14 * pulse) : (isLocal ? 68 : 54);
        TableBlockEntityRenderer.renderOpaqueColoredQuad3D(
                poseStack, bufferSource,
                plaqueW + borderThick * 2.0F,
                plaqueH + borderThick * 2.0F,
                plaqueLight, br, bg, bb);

        // Deep high-contrast dark plaque face for crisp text readability
        poseStack.translate(0.0F, 0.0003F, 0.0F);
        int bgR = isActiveTurn ? 14 : 8;
        int bgG = isActiveTurn ? 30 : 18;
        int bgB = isActiveTurn ? 19 : 13;
        TableBlockEntityRenderer.renderOpaqueColoredQuad3D(
                poseStack, bufferSource, plaqueW, plaqueH,
                plaqueLight, bgR, bgG, bgB);

        // Thin active-turn accent line along inner plaque edge
        if (isActiveTurn) {
            float lineW = plaqueW - 0.020F;
            float lineH = 0.0075F;
            float lineZ = plaqueH * 0.5F - lineH * 0.5F - 0.003F;
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0003F, lineZ);
            TableBlockEntityRenderer.renderOpaqueColoredQuad3D(
                    poseStack, bufferSource, lineW, lineH,
                    plaqueLight,
                    Math.min(255, Math.round(stR * (0.76F + 0.16F * pulse))),
                    Math.min(255, Math.round(stG * (0.76F + 0.16F * pulse))),
                    Math.min(255, Math.round(stB * (0.76F + 0.16F * pulse))));
            poseStack.popPose();
        }

        // Compact status pip on the left of the name (small jewel accent, no neon washout)
        float pipX = -contentW * 0.5F + pipSize * 0.5F;
        poseStack.pushPose();
        poseStack.translate(pipX, 0.0004F, 0.0F);
        TableBlockEntityRenderer.renderOpaqueColoredQuad3D(
                poseStack, bufferSource, pipSize + 0.006F, pipSize + 0.006F,
                plaqueLight, 38, 26, 16);
        poseStack.translate(0.0F, 0.0002F, 0.0F);
        int pipR = isActiveTurn ? Math.min(255, Math.round(stR * (0.82F + 0.18F * pulse))) : Math.max(48, stR / 2);
        int pipG = isActiveTurn ? Math.min(255, Math.round(stG * (0.82F + 0.18F * pulse))) : Math.max(58, stG / 2);
        int pipB = isActiveTurn ? Math.min(255, Math.round(stB * (0.82F + 0.18F * pulse))) : Math.max(48, stB / 2);
        TableBlockEntityRenderer.renderOpaqueColoredQuad3D(
                poseStack, bufferSource, pipSize, pipSize,
                isActiveTurn ? LightTexture.FULL_BRIGHT : plaqueLight,
                pipR, pipG, pipB);
        poseStack.popPose();
        poseStack.popPose();

        // Pass 2: Crisp readable text aligned to the right of the status pip
        int nameColor = nameColorOverrideRgb > 0
                ? (0xFF000000 | (nameColorOverrideRgb & 0x00FFFFFF))
                : (0xFF000000 | (isActiveTurn ? 0xFFF4CE : (isLocal ? 0xC6F7C8 : 0xF5ECD4)));
        int sepColor = 0xFFB8A274;
        int statusColor = 0xFF000000 | (statusColorRgb & 0x00FFFFFF);

        poseStack.pushPose();
        poseStack.translate(rx, railTopY + 0.0014F, rz);
        poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
        poseStack.scale(scale, scale, scale);

        Matrix4f textMat = poseStack.last().pose();
        float textOriginLocalX = -contentW * 0.5F + pipSize + pipGap;
        float startX = textOriginLocalX / scale;
        float textY = -4.5F;
        font.drawInBatch(pureName, startX, textY, nameColor, true,
                textMat, bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        if (hasStatus) {
            font.drawInBatch(sep, startX + nameW, textY, sepColor, false,
                    textMat, bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            font.drawInBatch(trimmedStatus, startX + nameW + sepW, textY, statusColor, true,
                    textMat, bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }
        poseStack.popPose();
    }

    /** Resolved world-local anchor position for a participant's nametag / floating icon. */
    public record ParticipantAnchor(float x, float headY, float z) {
    }

    /** Resolves the chair yaw angle in radians for a slot, preferring the placed ChairBlock facing if present. */
    public static float resolveChairYawRad(Level level, BlockPos tablePos, TableChairSlots.Slot slot) {
        Direction chairFacing = slot.facing();
        BlockState chairState = level.getBlockState(TableChairSlots.slotPos(tablePos, slot));
        if (chairState.getBlock() instanceof ChairBlock) {
            chairFacing = chairState.getValue(ChairBlock.FACING);
        }
        return TableChairSlots.yawRadForFacing(chairFacing);
    }

    /**
     * Renders an opponent's card fan floating cleanly in 3D space above the outer table edge
     * in front of their seat (detached from the player/villager body model, clear of personal chips
     * and the central playfield).
     */
    private static void renderFloatingSeatHandFan(BlockPos tablePos,
                                                  TableChairSlots.Slot slot,
                                                  float chairYawRad,
                                                  int cardCount,
                                                  long nowNs,
                                                  PoseStack poseStack,
                                                  MultiBufferSource bufferSource,
                                                  int packedLight) {
        if (cardCount <= 0) {
            return;
        }
        float bob = nowNs > 0L
                ? (float) Math.sin((nowNs / 1_600_000_000.0) * Math.PI * 2.0 + slot.index() * 1.15) * 0.010F
                : 0.0F;
        TableSeatLayout.SeatVisualAnchors anchors = TableSeatLayout.computeSeatAnchors(slot.dx(), slot.dz());
        poseStack.pushPose();
        poseStack.translate(anchors.handFanX(), 0.275F + bob, anchors.handFanZ());
        poseStack.mulPose(Axis.YP.rotation(chairYawRad));
        renderHandFanInHands(tablePos, slot.index(), poseStack, bufferSource, packedLight, cardCount, nowNs);
        poseStack.popPose();
    }

    /** Renders a ghost bot villager, its chair, its 3D floating hand fan, and any active floating emote. */
    public static ParticipantAnchor renderBotSeat(Level level,
                                                  BlockPos tablePos,
                                                  TableChairSlots.Slot slot,
                                                  UUID botUuid,
                                                  int cardCount,
                                                  float chairYawRad,
                                                  long nowNs,
                                                  PoseStack poseStack,
                                                  MultiBufferSource bufferSource,
                                                  int packedLight,
                                                  int packedOverlay) {
        renderGhostBotAndChair(level, tablePos, slot, poseStack, bufferSource, packedLight, packedOverlay);
        float bx = slot.dx();
        float bz = slot.dz();
        renderFloatingSeatHandFan(tablePos, slot, chairYawRad, cardCount, nowNs, poseStack, bufferSource, packedLight);
        float headTopY = 2.52F - TableBlockEntityRenderer.TABLE_TOP_Y;
        renderFloatingEmoteIfActive(tablePos, botUuid, poseStack, bufferSource, bx, headTopY + 0.42F, bz);
        return new ParticipantAnchor(bx, headTopY, bz);
    }

    /** Renders a human participant's 3D floating hand fan (or armrest stack) and any active floating emote. */
    public static ParticipantAnchor renderHumanSeat(Level level,
                                                    BlockPos tablePos,
                                                    TableChairSlots.Slot slot,
                                                    UUID playerUuid,
                                                    @Nullable UUID viewerUuid,
                                                    int cardCount,
                                                    boolean leftTable,
                                                    boolean isLocal,
                                                    boolean hideOwnFan,
                                                    boolean isActiveOpenTable,
                                                    float chairYawRad,
                                                    float partialTick,
                                                    long nowNs,
                                                    PoseStack poseStack,
                                                    MultiBufferSource bufferSource,
                                                    int packedLight) {
        double tableCenterX = tablePos.getX() + 0.5D;
        double tableTopY = tablePos.getY() + TableBlockEntityRenderer.TABLE_TOP_Y;
        double tableCenterZ = tablePos.getZ() + 0.5D;

        Player remote = level.getPlayerByUUID(playerUuid);
        float px;
        float pz;
        float headY;
        if (remote != null && !leftTable) {
            double wx = Mth.lerp(partialTick, remote.xo, remote.getX());
            double wy = Mth.lerp(partialTick, remote.yo, remote.getY());
            double wz = Mth.lerp(partialTick, remote.zo, remote.getZ());
            px = (float) (wx - tableCenterX);
            pz = (float) (wz - tableCenterZ);
            headY = (float) ((wy + remote.getBbHeight() + 0.55D) - tableTopY);
        } else {
            px = slot.dx();
            pz = slot.dz();
            headY = 2.52F - TableBlockEntityRenderer.TABLE_TOP_Y;
        }

        boolean cardsOnArmrest = leftTable || (isLocal && (TableCameraManager.isFreeLookActive() || !isActiveOpenTable));
        if (cardCount > 0) {
            if (cardsOnArmrest) {
                poseStack.pushPose();
                poseStack.translate(slot.dx(), 0.926F - TableBlockEntityRenderer.TABLE_TOP_Y, slot.dz());
                poseStack.mulPose(Axis.YP.rotation(chairYawRad));
                renderArmrestCards(poseStack, bufferSource, packedLight, cardCount);
                poseStack.popPose();
            } else if (!(hideOwnFan && viewerUuid != null && viewerUuid.equals(playerUuid))) {
                renderFloatingSeatHandFan(tablePos, slot, chairYawRad, cardCount, nowNs, poseStack, bufferSource, packedLight);
            }
        }
        renderFloatingEmoteIfActive(tablePos, playerUuid, poseStack, bufferSource, px, headY + 0.42F, pz);
        return new ParticipantAnchor(px, headY, pz);
    }
}
