import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * Generates 128x128 lobby game icons for Overdeck using the actual classic deck card textures
 * from {@code src/main/resources/assets/overdeck/textures/gui/cards/}:
 * - games/durak.png (128x128): fanned classic Ace of Spades + Trump Ace of Hearts
 * - games/queen_of_spades.png (128x128): classic Queen of Spades
 * - games/devyatka.png (128x128): classic 9 of Diamonds flanked by 8 and 10 of Diamonds
 * - games/chest.png (128x128): open oak chest with 4 fanned classic Aces
 */
public final class IconAndMysteryCardGenerator {
    private static final String TEX_ROOT = "src/main/resources/assets/overdeck/textures/gui";
    private static final String CARDS_DIR = TEX_ROOT + "/cards";

    private static final Color GOLD = new Color(0xCF, 0xA2, 0x4A);
    private static final Color GOLD_BRIGHT = new Color(0xF3, 0xD5, 0x78);
    private static final Color GOLD_DARK = new Color(0x7C, 0x5C, 0x20);

    public static void main(String[] args) throws IOException {
        new File(TEX_ROOT, "games").mkdirs();

        save(generateDurakIcon(), TEX_ROOT + "/games/durak.png");
        save(generateQueenOfSpadesIcon(), TEX_ROOT + "/games/queen_of_spades.png");
        save(generateDevyatkaIcon(), TEX_ROOT + "/games/devyatka.png");
        save(generateChestIcon(), TEX_ROOT + "/games/chest.png");
        save(generateModLogo(), "src/main/resources/logo.png");
    }

    private static BufferedImage loadCard(String name) throws IOException {
        File f = new File(CARDS_DIR, name + ".png");
        if (!f.exists()) {
            throw new IOException("Classic card texture not found: " + f.getAbsolutePath());
        }
        return ImageIO.read(f);
    }

    private static void save(BufferedImage img, String path) throws IOException {
        File out = new File(path);
        ImageIO.write(img, "PNG", out);
        System.out.println("Generated " + path + " (" + img.getWidth() + "x" + img.getHeight() + ")");
    }

    private static Graphics2D smoothGraphics(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        return g;
    }

    /**
     * Draws a scaled classic card sprite centered at (cx, cy) with optional rotation,
     * drop shadow, and subtle outer border for crisp separation against dark UI panels.
     */
    private static void drawCardSprite(Graphics2D g,
                                       BufferedImage card,
                                       double cx,
                                       double cy,
                                       int w,
                                       int h,
                                       double angleDeg,
                                       boolean goldRim,
                                       float shadeAlpha) {
        AffineTransform old = g.getTransform();
        g.translate(cx, cy);
        if (angleDeg != 0.0) {
            g.rotate(Math.toRadians(angleDeg));
        }

        int x = -w / 2;
        int y = -h / 2;
        int arc = Math.max(4, w / 9);

        // Soft drop shadow
        g.setColor(new Color(0, 0, 0, 125));
        g.fill(new RoundRectangle2D.Double(x + 2.5, y + 3.5, w, h, arc, arc));

        // Dark hairline backing so card corners stay sharp
        g.setColor(new Color(0x1E, 0x16, 0x10));
        g.fill(new RoundRectangle2D.Double(x - 1, y - 1, w + 2, h + 2, arc + 1, arc + 1));

        // Clip to rounded card bounds and blit actual classic card texture
        java.awt.Shape oldClip = g.getClip();
        g.clip(new RoundRectangle2D.Double(x, y, w, h, arc, arc));
        g.drawImage(card, x, y, w, h, null);

        if (shadeAlpha > 0.0f) {
            g.setColor(new Color(12, 18, 14, Math.min(255, Math.round(shadeAlpha * 255))));
            g.fillRect(x, y, w, h);
        }
        g.setClip(oldClip);

        if (goldRim) {
            g.setColor(GOLD);
            g.setStroke(new BasicStroke(1.6f));
            g.draw(new RoundRectangle2D.Double(x + 0.5, y + 0.5, w - 1.0, h - 1.0, arc, arc));
        }

        g.setTransform(old);
    }

    private static BufferedImage generateDurakIcon() throws IOException {
        int s = 128;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smoothGraphics(img);

        BufferedImage aceSpades = loadCard("spades_ace");
        BufferedImage aceHearts = loadCard("hearts_ace");

        // Warm golden aura behind fanned cards
        g.setColor(new Color(0xCF, 0xA2, 0x4A, 50));
        g.fill(new Ellipse2D.Double(10, 16, 108, 96));
        g.setColor(new Color(0xF3, 0xD5, 0x78, 38));
        g.fill(new Ellipse2D.Double(22, 26, 84, 76));

        // Back card: classic Ace of Spades
        drawCardSprite(g, aceSpades, 45, 66, 58, 87, -15.5, false, 0.08f);
        // Front card: classic Trump Ace of Hearts
        drawCardSprite(g, aceHearts, 81, 66, 58, 87, 13.5, true, 0.0f);

        // Golden sparkles
        drawSparkle(g, 19, 21, 7, GOLD_BRIGHT);
        drawSparkle(g, 110, 24, 6, GOLD_BRIGHT);
        drawSparkle(g, 64, 13, 5, GOLD);
        drawSparkle(g, 17, 103, 5, GOLD);

        g.dispose();
        return img;
    }

    private static BufferedImage generateQueenOfSpadesIcon() throws IOException {
        int s = 128;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smoothGraphics(img);

        BufferedImage queenSpades = loadCard("spades_queen");

        // Soft royal purple aura
        g.setColor(new Color(0x6C, 0x3A, 0x99, 65));
        g.fill(new Ellipse2D.Double(14, 10, 100, 108));

        // Centered classic Queen of Spades (2:3 ratio)
        drawCardSprite(g, queenSpades, 64, 64, 76, 114, 0.0, true, 0.0f);

        drawSparkle(g, 14, 24, 6, GOLD_BRIGHT);
        drawSparkle(g, 114, 98, 6, GOLD_BRIGHT);

        g.dispose();
        return img;
    }

    private static BufferedImage generateDevyatkaIcon() throws IOException {
        int s = 128;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smoothGraphics(img);

        BufferedImage d8 = loadCard("diamonds_8");
        BufferedImage d9 = loadCard("diamonds_9");
        BufferedImage d10 = loadCard("diamonds_10");

        // Warm crimson-gold aura
        g.setColor(new Color(0xC9, 0x24, 0x2B, 38));
        g.fill(new Ellipse2D.Double(12, 18, 104, 92));

        // Flanking classic 8♦ and 10♦ slightly behind
        drawCardSprite(g, d8, 33, 66, 52, 78, -8.0, false, 0.14f);
        drawCardSprite(g, d10, 95, 66, 52, 78, 8.0, false, 0.14f);

        // Center classic 9♦ prominently in front
        drawCardSprite(g, d9, 64, 64, 68, 102, 0.0, true, 0.0f);

        drawSparkle(g, 16, 18, 6, GOLD_BRIGHT);
        drawSparkle(g, 112, 108, 6, GOLD_BRIGHT);

        g.dispose();
        return img;
    }

    private static BufferedImage generateChestIcon() throws IOException {
        int s = 128;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smoothGraphics(img);

        BufferedImage[] aces = {
                loadCard("spades_ace"),
                loadCard("hearts_ace"),
                loadCard("diamonds_ace"),
                loadCard("clubs_ace")
        };

        // Warm golden aura behind cards
        g.setColor(new Color(0xF5, 0xC8, 0x52, 52));
        g.fill(new Ellipse2D.Double(12, 10, 104, 78));

        // 4 fanned classic Aces rising prominently out of the chest
        double[] angles = {-24.0, -8.0, 8.0, 24.0};
        double[] cx = {37.0, 55.0, 73.0, 91.0};
        double[] cy = {52.0, 44.0, 44.0, 52.0};
        for (int i = 0; i < 4; i++) {
            drawCardSprite(g, aces[i], cx[i], cy[i], 42, 63, angles[i], false, 0.0f);
        }

        // Drop shadow under chest
        g.setColor(new Color(0, 0, 0, 100));
        g.fill(new Ellipse2D.Double(18, 108, 92, 14));

        // Chest main body (oak planks, positioned cleanly over lower card edges)
        g.setColor(new Color(0x2C, 0x18, 0x0A));
        g.fill(new RoundRectangle2D.Double(16, 64, 96, 52, 8, 8));
        g.setPaint(new GradientPaint(16, 66, new Color(0x9A, 0x62, 0x32), 16, 112, new Color(0x5B, 0x36, 0x18)));
        g.fill(new RoundRectangle2D.Double(20, 68, 88, 44, 5, 5));

        // Plank dividers
        g.setColor(new Color(0x3E, 0x24, 0x10));
        g.fillRect(20, 79, 88, 2);
        g.fillRect(20, 90, 88, 2);
        g.fillRect(20, 101, 88, 2);

        // Dark metal & gold bands
        g.setColor(GOLD_DARK);
        g.fillRect(20, 66, 88, 6);
        g.fillRect(20, 106, 88, 6);
        g.fillRect(30, 66, 10, 46);
        g.fillRect(88, 66, 10, 46);
        g.setColor(GOLD);
        g.fillRect(22, 68, 84, 2);
        g.fillRect(32, 68, 6, 42);
        g.fillRect(90, 68, 6, 42);

        // Gleaming gold lockplate
        g.setColor(GOLD_DARK);
        g.fill(new RoundRectangle2D.Double(54, 66, 20, 22, 4, 4));
        g.setColor(GOLD_BRIGHT);
        g.fill(new RoundRectangle2D.Double(56, 68, 16, 18, 3, 3));
        g.setColor(new Color(0x28, 0x1C, 0x0C));
        g.fillOval(61, 73, 6, 6);
        g.fillRect(63, 77, 2, 5);

        drawSparkle(g, 16, 20, 6, GOLD_BRIGHT);
        drawSparkle(g, 112, 20, 6, GOLD_BRIGHT);

        g.dispose();
        return img;
    }

    /**
     * Generates the 512x512 square Overdeck mod icon (for NeoForge Mods screen, CurseForge, and Modrinth):
     * dark walnut frame, warm lamp-lit emerald baize felt, double antique-brass rings, and a 4-card royal fan
     * representing Overdeck's games (Queen of Spades, 9 of Diamonds, Ace of Clubs, Ace of Hearts).
     */
    private static BufferedImage generateModLogo() throws IOException {
        int s = 512;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smoothGraphics(img);

        // Rounded dark walnut outer tile
        int pad = 12;
        int outerSize = s - pad * 2;
        RoundRectangle2D outer = new RoundRectangle2D.Double(pad, pad, outerSize, outerSize, 72, 72);
        g.setPaint(new GradientPaint(0, pad, new Color(0x4E, 0x30, 0x1B), 0, s - pad, new Color(0x23, 0x13, 0x09)));
        g.fill(outer);

        // Outer antique-brass bevel border
        g.setColor(GOLD_DARK);
        g.setStroke(new BasicStroke(10f));
        g.draw(new RoundRectangle2D.Double(pad + 5, pad + 5, outerSize - 10, outerSize - 10, 68, 68));
        g.setColor(GOLD);
        g.setStroke(new BasicStroke(3.5f));
        g.draw(new RoundRectangle2D.Double(pad + 14, pad + 14, outerSize - 28, outerSize - 28, 60, 60));

        // Emerald baize tabletop circle with warm central lamp vignette
        int feltMargin = 42;
        int feltDiam = s - feltMargin * 2;
        Ellipse2D felt = new Ellipse2D.Double(feltMargin, feltMargin, feltDiam, feltDiam);
        g.setPaint(new RadialGradientPaint(
                s / 2f, s * 0.44f, feltDiam * 0.56f,
                new float[]{0.0f, 0.55f, 1.0f},
                new Color[]{
                        new Color(0x24, 0x6F, 0x45),
                        new Color(0x14, 0x49, 0x2C),
                        new Color(0x0B, 0x2B, 0x1A)
                }
        ));
        g.fill(felt);

        // Double antique-brass tabletop ring
        g.setColor(GOLD_DARK);
        g.setStroke(new BasicStroke(10f));
        g.draw(felt);
        g.setColor(GOLD);
        g.setStroke(new BasicStroke(3.5f));
        g.draw(new Ellipse2D.Double(feltMargin + 14, feltMargin + 14, feltDiam - 28, feltDiam - 28));
        g.setColor(new Color(0xCF, 0xA2, 0x4A, 110));
        g.setStroke(new BasicStroke(1.8f));
        g.draw(new Ellipse2D.Double(feltMargin + 26, feltMargin + 26, feltDiam - 52, feltDiam - 52));

        // Soft ambient glow behind cards
        g.setPaint(new RadialGradientPaint(
                s / 2f, s * 0.50f, 170f,
                new float[]{0.0f, 1.0f},
                new Color[]{new Color(0xF3, 0xD5, 0x78, 55), new Color(0xF3, 0xD5, 0x78, 0)}
        ));
        g.fillOval(s / 2 - 170, s / 2 - 170, 340, 340);

        // 4-card royal fan using actual classic deck sprites
        BufferedImage[] fan = new BufferedImage[]{
                loadCard("clubs_ace"),
                loadCard("diamonds_9"),
                loadCard("spades_queen"),
                loadCard("hearts_ace")
        };
        double[] cx = {166, 224, 286, 346};
        double[] cy = {284, 250, 246, 280};
        double[] angles = {-24.0, -8.5, 8.0, 24.0};
        boolean[] goldRim = {false, false, true, true};
        for (int i = 0; i < fan.length; i++) {
            drawCardSprite(g, fan[i], cx[i], cy[i], 144, 216, angles[i], goldRim[i], 0.0f);
        }

        // Subtle corner brass accents & sparkles
        drawSparkle(g, 92, 92, 16, GOLD_BRIGHT);
        drawSparkle(g, s - 92, 92, 16, GOLD_BRIGHT);
        drawSparkle(g, 92, s - 92, 12, GOLD);
        drawSparkle(g, s - 92, s - 92, 12, GOLD);

        g.dispose();
        return img;
    }

    private static void drawSparkle(Graphics2D g, int cx, int cy, int r, Color c) {
        g.setColor(c);
        g.setStroke(new BasicStroke(1.5f));
        g.drawLine(cx - r, cy, cx + r, cy);
        g.drawLine(cx, cy - r, cx, cy + r);
        g.fillRect(cx - 1, cy - 1, 3, 3);
    }
}
