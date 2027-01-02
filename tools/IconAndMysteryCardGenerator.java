import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Generates high-resolution 256x256 lobby game icons for Overdeck directly from the
 * classic card deck sprite atlas ({@code assets/overdeck/textures/gui/atlases/classic.png}).
 *
 * Each icon uses real classic-deck cards arranged to express the core identity of the game:
 * - durak.png           : Trump 6 of Hearts beating Ace of Spades
 * - queen_of_spades.png : Queen of Spades flanked by two face-down classic card backs
 * - devyatka.png        : Ascending diamond sequence 8♦ -> 9♦ (highlighted) -> 10♦
 * - chest.png           : 4-of-a-kind fan of all four Aces (A♠, A♥, A♣, A♦)
 * - kozel.png           : Supreme trump 6♣ in front of permanent trumps Q♣ and J♣
 *
 * Usage:
 *   javac tools/IconAndMysteryCardGenerator.java && java -cp tools IconAndMysteryCardGenerator
 */
public final class IconAndMysteryCardGenerator {
    private static final Path GUI_ROOT = Path.of("src/main/resources/assets/overdeck/textures/gui");
    private static final Path CLASSIC_ATLAS = GUI_ROOT.resolve("atlases/classic.png");
    private static final Path GAMES_DIR = GUI_ROOT.resolve("games");

    private static final int ATLAS_COLS = 8;
    private static final int CELL_W = 128;
    private static final int CELL_H = 192;

    // Suits and ranks match CardAtlasPacker order:
    // suits = [hearts(0), diamonds(1), clubs(2), spades(3)]
    // ranks = [2(0), 3(1), 4(2), 5(3), 6(4), 7(5), 8(6), 9(7), 10(8), J(9), Q(10), K(11), A(12)]
    private static final int SUIT_HEARTS = 0;
    private static final int SUIT_DIAMONDS = 1;
    private static final int SUIT_CLUBS = 2;
    private static final int SUIT_SPADES = 3;

    private static final int RANK_6 = 4;
    private static final int RANK_8 = 6;
    private static final int RANK_9 = 7;
    private static final int RANK_10 = 8;
    private static final int RANK_J = 9;
    private static final int RANK_Q = 10;
    private static final int RANK_A = 12;
    private static final int SLOT_CARD_BACK = 52;

    private static final int WORK_SIZE = 512;
    private static final int OUT_SIZE = 256;

    private static final Color GOLD = new Color(0xD8, 0xA9, 0x4E);
    private static final Color GOLD_BRIGHT = new Color(0xF8, 0xDC, 0x82);
    private static final Color PURPLE_TRUMP = new Color(0x9A, 0x66, 0xE8);
    private static final Color CRIMSON_AURA = new Color(0x96, 0x26, 0x3A);

    public static void main(String[] args) throws IOException {
        if (!Files.isRegularFile(CLASSIC_ATLAS)) {
            throw new IOException("Classic atlas not found: " + CLASSIC_ATLAS.toAbsolutePath());
        }
        BufferedImage atlas = ImageIO.read(CLASSIC_ATLAS.toFile());
        Files.createDirectories(GAMES_DIR);

        saveDownscaled(generateDurakIcon(atlas), GAMES_DIR.resolve("durak.png"));
        saveDownscaled(generateQueenOfSpadesIcon(atlas), GAMES_DIR.resolve("queen_of_spades.png"));
        saveDownscaled(generateDevyatkaIcon(atlas), GAMES_DIR.resolve("devyatka.png"));
        saveDownscaled(generateChestIcon(atlas), GAMES_DIR.resolve("chest.png"));
        saveDownscaled(generateKozelIcon(atlas), GAMES_DIR.resolve("kozel.png"));
    }

    private static BufferedImage sliceCard(BufferedImage atlas, int suit, int rank) {
        return sliceSlot(atlas, suit * 13 + rank);
    }

    private static BufferedImage sliceSlot(BufferedImage atlas, int slotIndex) {
        int col = slotIndex % ATLAS_COLS;
        int row = slotIndex / ATLAS_COLS;
        return atlas.getSubimage(col * CELL_W, row * CELL_H, CELL_W, CELL_H);
    }

    private static BufferedImage newWorkCanvas() {
        return new BufferedImage(WORK_SIZE, WORK_SIZE, BufferedImage.TYPE_INT_ARGB);
    }

    private static Graphics2D createQualityGraphics(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    private static void saveDownscaled(BufferedImage hiRes, Path outPath) throws IOException {
        BufferedImage out = new BufferedImage(OUT_SIZE, OUT_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = createQualityGraphics(out);
        g.drawImage(hiRes, 0, 0, OUT_SIZE, OUT_SIZE, null);
        g.dispose();
        ImageIO.write(out, "PNG", outPath.toFile());
        System.out.printf("Generated %s (%dx%d, %.1f KB)%n",
                outPath, OUT_SIZE, OUT_SIZE, Files.size(outPath) / 1024.0);
    }

    private static void drawSoftAura(Graphics2D g, float cx, float cy, float radius, Color color, int centerAlpha) {
        RadialGradientPaint paint = new RadialGradientPaint(
                cx, cy, radius,
                new float[]{0.0f, 0.55f, 1.0f},
                new Color[]{
                        new Color(color.getRed(), color.getGreen(), color.getBlue(), centerAlpha),
                        new Color(color.getRed(), color.getGreen(), color.getBlue(), centerAlpha / 3),
                        new Color(color.getRed(), color.getGreen(), color.getBlue(), 0)
                }
        );
        g.setPaint(paint);
        g.fill(new Ellipse2D.Float(cx - radius, cy - radius, radius * 2, radius * 2));
    }

    /**
     * Draws a classic-deck card sprite with crisp nearest-neighbor pixel upscale inside
     * a smooth anti-aliased rounded card silhouette, drop shadow, and optional accent rim.
     */
    private static void drawCard(Graphics2D g,
                                 BufferedImage card,
                                 double cx,
                                 double cy,
                                 int w,
                                 int h,
                                 double angleDeg,
                                 Color rimColor,
                                 float rimWidth,
                                 float dimAlpha) {
        AffineTransform oldTx = g.getTransform();
        g.translate(cx, cy);
        if (angleDeg != 0.0) {
            g.rotate(Math.toRadians(angleDeg));
        }

        double x = -w / 2.0;
        double y = -h / 2.0;
        double arc = Math.max(14.0, w * 0.095);

        // Multi-layer soft drop shadow for depth
        g.setColor(new Color(0, 0, 0, 65));
        g.fill(new RoundRectangle2D.Double(x + 8, y + 12, w + 4, h + 4, arc + 4, arc + 4));
        g.setColor(new Color(0, 0, 0, 115));
        g.fill(new RoundRectangle2D.Double(x + 5, y + 8, w, h, arc + 2, arc + 2));

        // Crisp dark hairline outline
        g.setColor(new Color(0x19, 0x13, 0x0E, 245));
        g.fill(new RoundRectangle2D.Double(x - 3.5, y - 3.5, w + 7, h + 7, arc + 4, arc + 4));

        // Clip to rounded card and render crisp pixel-art classic face
        Shape oldClip = g.getClip();
        RoundRectangle2D cardShape = new RoundRectangle2D.Double(x, y, w, h, arc, arc);
        g.setClip(cardShape);

        // Use NEAREST_NEIGHBOR when scaling up 128x192 pixel art so indices & pips stay razor-sharp
        Object oldInterp = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        if (w >= CELL_W) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        } else {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        }
        g.drawImage(card, (int) Math.round(x), (int) Math.round(y), w, h, null);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, oldInterp);

        if (dimAlpha > 0.0f) {
            g.setColor(new Color(10, 16, 12, Math.min(255, Math.round(dimAlpha * 255))));
            g.fill(cardShape);
        }
        g.setClip(oldClip);

        // Subtle inner card border
        g.setColor(new Color(0x2A, 0x22, 0x18, 130));
        g.setStroke(new BasicStroke(2.0f));
        g.draw(new RoundRectangle2D.Double(x + 0.5, y + 0.5, w - 1.0, h - 1.0, arc, arc));

        // Optional highlight rim (gold / purple)
        if (rimColor != null && rimWidth > 0.0f) {
            g.setColor(rimColor);
            g.setStroke(new BasicStroke(rimWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new RoundRectangle2D.Double(x + rimWidth * 0.4, y + rimWidth * 0.4,
                    w - rimWidth * 0.8, h - rimWidth * 0.8, arc, arc));
        }

        g.setTransform(oldTx);
    }

    /**
     * Small crisp golden crown badge to mark a trump card.
     */
    private static void drawMiniCrown(Graphics2D g, double cx, double cy, double scale, Color fill, Color stroke) {
        AffineTransform old = g.getTransform();
        g.translate(cx, cy);
        g.scale(scale, scale);

        Path2D crown = new Path2D.Double();
        crown.moveTo(-24, 14);
        crown.lineTo(-28, -12);
        crown.lineTo(-11, 0);
        crown.lineTo(0, -18);
        crown.lineTo(11, 0);
        crown.lineTo(28, -12);
        crown.lineTo(24, 14);
        crown.closePath();

        // Shadow
        g.setColor(new Color(0, 0, 0, 120));
        g.translate(2, 3);
        g.fill(crown);
        g.translate(-2, -3);

        g.setColor(fill);
        g.fill(crown);
        g.setColor(stroke);
        g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(crown);

        // Base band
        g.setColor(stroke);
        g.fill(new RoundRectangle2D.Double(-24, 12, 48, 7, 4, 4));
        g.setTransform(old);
    }

    /**
     * 1. DURAK: Trump 6♥ beating attacking A♠ (classic "шестёрка бьёт туза").
     */
    private static BufferedImage generateDurakIcon(BufferedImage atlas) {
        BufferedImage img = newWorkCanvas();
        Graphics2D g = createQualityGraphics(img);

        drawSoftAura(g, 260, 260, 230, GOLD, 70);

        BufferedImage aceSpades = sliceCard(atlas, SUIT_SPADES, RANK_A);
        BufferedImage sixHearts = sliceCard(atlas, SUIT_HEARTS, RANK_6);

        // Attacking card (A♠) underneath on the left
        drawCard(g, aceSpades, 192, 248, 224, 336, -12.0, null, 0f, 0.08f);

        // Defending trump card (6♥) covering diagonally on the right with golden trump rim
        drawCard(g, sixHearts, 316, 276, 232, 348, 10.0, GOLD_BRIGHT, 6.0f, 0.0f);

        // Small golden crown perched over the trump 6♥
        drawMiniCrown(g, 370, 92, 1.15, GOLD_BRIGHT, new Color(0x6E, 0x4A, 0x10));

        g.dispose();
        return img;
    }

    /**
     * 2. QUEEN OF SPADES: Dreaded Q♠ front-and-center, flanked by two blind classic card backs.
     */
    private static BufferedImage generateQueenOfSpadesIcon(BufferedImage atlas) {
        BufferedImage img = newWorkCanvas();
        Graphics2D g = createQualityGraphics(img);

        drawSoftAura(g, 256, 260, 235, CRIMSON_AURA, 95);

        BufferedImage cardBack = sliceSlot(atlas, SLOT_CARD_BACK);
        BufferedImage queenSpades = sliceCard(atlas, SUIT_SPADES, RANK_Q);

        // Two face-down cards peeking out (blind draw from neighbor's hand)
        drawCard(g, cardBack, 148, 274, 200, 300, -21.0, null, 0f, 0.14f);
        drawCard(g, cardBack, 364, 274, 200, 300, 21.0, null, 0f, 0.14f);

        // Queen of Spades centered and prominent
        drawCard(g, queenSpades, 256, 254, 248, 372, 0.0, GOLD_BRIGHT, 6.0f, 0.0f);

        g.dispose();
        return img;
    }

    /**
     * 3. DEVYATKA: Ascending diamond layout 8♦ -> 9♦ (center start card) -> 10♦.
     */
    private static BufferedImage generateDevyatkaIcon(BufferedImage atlas) {
        BufferedImage img = newWorkCanvas();
        Graphics2D g = createQualityGraphics(img);

        drawSoftAura(g, 256, 256, 235, GOLD, 80);

        BufferedImage eightDiamonds = sliceCard(atlas, SUIT_DIAMONDS, RANK_8);
        BufferedImage nineDiamonds = sliceCard(atlas, SUIT_DIAMONDS, RANK_9);
        BufferedImage tenDiamonds = sliceCard(atlas, SUIT_DIAMONDS, RANK_10);

        // Ascending stepped fan: 8♦ (low left), 10♦ (high right), 9♦ (hero center)
        drawCard(g, eightDiamonds, 146, 286, 198, 297, -14.0, null, 0f, 0.10f);
        drawCard(g, tenDiamonds, 366, 232, 198, 297, 14.0, null, 0f, 0.10f);
        drawCard(g, nineDiamonds, 256, 260, 224, 336, 0.0, GOLD_BRIGHT, 6.5f, 0.0f);

        g.dispose();
        return img;
    }

    /**
     * 4. CHEST (Сундучок): Complete 4-of-a-kind set (all four Aces: A♠, A♥, A♣, A♦).
     */
    private static BufferedImage generateChestIcon(BufferedImage atlas) {
        BufferedImage img = newWorkCanvas();
        Graphics2D g = createQualityGraphics(img);

        drawSoftAura(g, 256, 268, 235, GOLD, 85);

        BufferedImage aceSpades = sliceCard(atlas, SUIT_SPADES, RANK_A);
        BufferedImage aceHearts = sliceCard(atlas, SUIT_HEARTS, RANK_A);
        BufferedImage aceClubs = sliceCard(atlas, SUIT_CLUBS, RANK_A);
        BufferedImage aceDiamonds = sliceCard(atlas, SUIT_DIAMONDS, RANK_A);

        // Wide, crystal-clear 4-card fan with clean margins so all 4 suit corners (A♠ A♥ A♣ A♦) read immediately
        int w = 178;
        int h = 267;
        drawCard(g, aceSpades, 140, 284, w, h, -22.0, GOLD, 4.0f, 0.10f);
        drawCard(g, aceHearts, 214, 254, w, h, -7.5, GOLD, 4.5f, 0.04f);
        drawCard(g, aceClubs, 294, 254, w, h, 7.5, GOLD, 4.5f, 0.04f);
        drawCard(g, aceDiamonds, 370, 284, w, h, 22.0, GOLD_BRIGHT, 5.5f, 0.0f);

        g.dispose();
        return img;
    }

    /**
     * 5. KOZEL: Supreme trump 6♣ in front of permanent trumps Q♣ and J♣.
     */
    private static BufferedImage generateKozelIcon(BufferedImage atlas) {
        BufferedImage img = newWorkCanvas();
        Graphics2D g = createQualityGraphics(img);

        drawSoftAura(g, 256, 258, 238, PURPLE_TRUMP, 95);

        BufferedImage queenClubs = sliceCard(atlas, SUIT_CLUBS, RANK_Q);
        BufferedImage jackClubs = sliceCard(atlas, SUIT_CLUBS, RANK_J);
        BufferedImage sixClubs = sliceCard(atlas, SUIT_CLUBS, RANK_6);

        // Permanent trump court cards Q♣ and J♣ behind
        drawCard(g, queenClubs, 152, 270, 196, 294, -17.0, PURPLE_TRUMP, 5.0f, 0.10f);
        drawCard(g, jackClubs, 360, 270, 196, 294, 17.0, PURPLE_TRUMP, 5.0f, 0.10f);

        // Supreme trump 6♣ centered in front with bright gold rim + crown
        drawCard(g, sixClubs, 256, 268, 228, 342, 0.0, GOLD_BRIGHT, 6.5f, 0.0f);
        drawMiniCrown(g, 256, 76, 1.12, GOLD_BRIGHT, new Color(0x52, 0x2B, 0x7A));

        g.dispose();
        return img;
    }
}
