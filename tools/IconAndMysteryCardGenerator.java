import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * Generates high-resolution pixel-crisp textures for DurakMod:
 * - card_back.png (128x192, golden question-mark default card back)
 * - games/durak.png (128x128)
 * - games/queen_of_spades.png (128x128)
 * - games/chest.png (128x128)
 */
public final class IconAndMysteryCardGenerator {
    private static final String TEX_ROOT = "src/main/resources/assets/durakmod/textures/gui";

    private static final Color GOLD = new Color(0xCF, 0xA2, 0x4A);
    private static final Color GOLD_BRIGHT = new Color(0xF3, 0xD5, 0x78);
    private static final Color GOLD_DARK = new Color(0x7C, 0x5C, 0x20);
    private static final Color INK = new Color(0x1E, 0x22, 0x2B);
    private static final Color RED = new Color(0xC9, 0x24, 0x2B);
    private static final Color RED_DARK = new Color(0x8A, 0x13, 0x18);
    private static final Color IVORY = new Color(0xF7, 0xF1, 0xE1);
    private static final Color IVORY_SHADE = new Color(0xDE, 0xD2, 0xB8);

    public static void main(String[] args) throws IOException {
        new File(TEX_ROOT, "games").mkdirs();

        save(generateMysteryCard(), TEX_ROOT + "/card_back.png");
        save(generateDurakIcon(), TEX_ROOT + "/games/durak.png");
        save(generateQueenOfSpadesIcon(), TEX_ROOT + "/games/queen_of_spades.png");
        save(generateChestIcon(), TEX_ROOT + "/games/chest.png");
    }

    private static void save(BufferedImage img, String path) throws IOException {
        File out = new File(path);
        ImageIO.write(img, "PNG", out);
        System.out.println("Generated " + path + " (" + img.getWidth() + "x" + img.getHeight() + ")");
    }

    private static Graphics2D crispGraphics(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
        return g;
    }

    private static BufferedImage generateMysteryCard() {
        int w = 128, h = 192;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = crispGraphics(img);

        // Outer dark silhouette
        g.setColor(new Color(0x14, 0x0F, 0x0A));
        g.fill(new RoundRectangle2D.Double(2, 2, w - 4, h - 4, 16, 16));

        // Velvet emerald-graphite gradient interior
        g.setPaint(new GradientPaint(0, 6, new Color(0x0E, 0x2E, 0x1E), 0, h - 6, new Color(0x07, 0x17, 0x10)));
        g.fill(new RoundRectangle2D.Double(5, 5, w - 10, h - 10, 12, 12));

        // Subtle woven diamond crosshatch
        g.setColor(new Color(0x19, 0x45, 0x2E, 95));
        for (int i = -h; i < w + h; i += 10) {
            g.drawLine(i, 10, i + h, h - 10);
            g.drawLine(i, h - 10, i + h, 10);
        }
        // Re-mask corners cleanly
        g.setColor(new Color(0, 0, 0, 0));

        // Double gold filigree border
        g.setStroke(new BasicStroke(3));
        g.setColor(GOLD_DARK);
        g.draw(new RoundRectangle2D.Double(7, 7, w - 14, h - 14, 10, 10));
        g.setStroke(new BasicStroke(2));
        g.setColor(GOLD);
        g.draw(new RoundRectangle2D.Double(10, 10, w - 20, h - 20, 8, 8));
        g.setStroke(new BasicStroke(1));
        g.setColor(GOLD_BRIGHT);
        g.draw(new RoundRectangle2D.Double(15, 15, w - 30, h - 30, 6, 6));

        // Corner decorative brackets
        drawCornerDiamond(g, 19, 19, 4, GOLD_BRIGHT);
        drawCornerDiamond(g, w - 19, 19, 4, GOLD_BRIGHT);
        drawCornerDiamond(g, 19, h - 19, 4, GOLD_BRIGHT);
        drawCornerDiamond(g, w - 19, h - 19, 4, GOLD_BRIGHT);

        // Top-left '?' index + tiny diamond
        drawQuestionCorner(g, 24, 38, GOLD_BRIGHT, GOLD_DARK);
        // Bottom-right upside-down '?' index
        AffineTransform old = g.getTransform();
        g.rotate(Math.PI, w / 2.0, h / 2.0);
        drawQuestionCorner(g, 24, 38, GOLD_BRIGHT, GOLD_DARK);
        g.setTransform(old);

        // Center golden medallion ring
        int cx = w / 2, cy = h / 2;
        g.setPaint(new GradientPaint(cx - 32, cy - 32, new Color(0x16, 0x3D, 0x28), cx + 32, cy + 32, new Color(0x0A, 0x1E, 0x14)));
        g.fill(new Ellipse2D.Double(cx - 36, cy - 36, 72, 72));
        g.setStroke(new BasicStroke(3));
        g.setColor(GOLD_DARK);
        g.draw(new Ellipse2D.Double(cx - 36, cy - 36, 72, 72));
        g.setStroke(new BasicStroke(2));
        g.setColor(GOLD);
        g.draw(new Ellipse2D.Double(cx - 33, cy - 33, 66, 66));
        g.setStroke(new BasicStroke(1));
        g.setColor(GOLD_BRIGHT);
        g.draw(new Ellipse2D.Double(cx - 28, cy - 28, 56, 56));

        // 4 muted suit silhouettes at N/S/E/W
        Color mutedSuit = new Color(0x8C, 0x7A, 0x45, 200);
        drawSpade(g, cx, cy - 50, 9, mutedSuit);
        drawHeart(g, cx, cy + 50, 9, mutedSuit);
        drawDiamond(g, cx - 44, cy, 8, mutedSuit);
        drawClub(g, cx + 44, cy, 8, mutedSuit);

        // Large stylized '?' in medallion center
        Font qFont = new Font("Serif", Font.BOLD, 56);
        g.setFont(qFont);
        FontMetrics fm = g.getFontMetrics();
        String q = "?";
        int qx = cx - fm.stringWidth(q) / 2;
        int qy = cy + fm.getAscent() / 2 - 7;
        g.setColor(GOLD_DARK);
        g.drawString(q, qx + 2, qy + 2);
        g.setColor(GOLD_BRIGHT);
        g.drawString(q, qx, qy);

        g.dispose();
        return img;
    }

    private static void drawQuestionCorner(Graphics2D g, int x, int y, Color fg, Color shadow) {
        g.setFont(new Font("Serif", Font.BOLD, 24));
        g.setColor(shadow);
        g.drawString("?", x + 1, y + 1);
        g.setColor(fg);
        g.drawString("?", x, y);
        drawCornerDiamond(g, x + 6, y + 10, 4, fg);
    }

    private static BufferedImage generateDurakIcon() {
        int s = 128;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = crispGraphics(img);

        // Warm golden aura behind fanned cards
        g.setColor(new Color(0xCF, 0xA2, 0x4A, 55));
        g.fill(new Ellipse2D.Double(12, 18, 104, 92));
        g.setColor(new Color(0xF3, 0xD5, 0x78, 45));
        g.fill(new Ellipse2D.Double(24, 28, 80, 72));

        // Left/back card: Ace of Spades
        AffineTransform old = g.getTransform();
        g.translate(46, 66);
        g.rotate(Math.toRadians(-16));
        drawMiniPlayingCard(g, -28, -42, 56, 84, "A", false, true);
        g.setTransform(old);

        // Drop shadow between cards
        g.translate(78, 66);
        g.rotate(Math.toRadians(14));
        g.setColor(new Color(0, 0, 0, 110));
        g.fill(new RoundRectangle2D.Double(-31, -40, 58, 86, 8, 8));
        // Right/front card: Trump Ace of Hearts
        drawMiniPlayingCard(g, -28, -42, 56, 84, "A", true, false);
        g.setTransform(old);

        // Golden sparkles
        drawSparkle(g, 20, 22, 7, GOLD_BRIGHT);
        drawSparkle(g, 109, 26, 6, GOLD_BRIGHT);
        drawSparkle(g, 64, 14, 5, GOLD);
        drawSparkle(g, 18, 102, 5, GOLD);

        g.dispose();
        return img;
    }

    private static void drawMiniPlayingCard(Graphics2D g, int x, int y, int w, int h, String rank, boolean heart, boolean spade) {
        g.setColor(new Color(0x26, 0x1D, 0x16));
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 8, 8));
        g.setPaint(new GradientPaint(x, y, IVORY, x + w, y + h, IVORY_SHADE));
        g.fill(new RoundRectangle2D.Double(x + 2, y + 2, w - 4, h - 4, 6, 6));
        g.setColor(heart ? GOLD : new Color(0xC9, 0xBE, 0xA6));
        g.setStroke(new BasicStroke(heart ? 2 : 1));
        g.draw(new RoundRectangle2D.Double(x + 5, y + 5, w - 10, h - 10, 4, 4));

        Color c = heart ? RED : INK;
        g.setColor(c);
        g.setFont(new Font("SansSerif", Font.BOLD, 16));
        g.drawString(rank, x + 8, y + 20);
        if (heart) {
            drawHeart(g, x + 13, y + 30, 5, c);
            drawHeart(g, x + w / 2, y + h / 2 + 4, 15, c);
            drawHeart(g, x + w - 13, y + h - 22, 5, c);
        } else if (spade) {
            drawSpade(g, x + 13, y + 30, 5, c);
            drawSpade(g, x + w / 2, y + h / 2 + 4, 15, c);
            drawSpade(g, x + w - 13, y + h - 22, 5, c);
        }
    }

    private static BufferedImage generateQueenOfSpadesIcon() {
        int s = 128;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = crispGraphics(img);

        // Soft royal purple/gold aura
        g.setColor(new Color(0x6C, 0x3A, 0x99, 65));
        g.fill(new Ellipse2D.Double(14, 10, 100, 108));

        // Shadow + card frame
        int x = 22, y = 8, w = 84, h = 112;
        g.setColor(new Color(0, 0, 0, 110));
        g.fill(new RoundRectangle2D.Double(x + 3, y + 4, w, h, 10, 10));
        g.setColor(new Color(0x26, 0x1D, 0x16));
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 10, 10));
        g.setPaint(new GradientPaint(x, y, IVORY, x + w, y + h, IVORY_SHADE));
        g.fill(new RoundRectangle2D.Double(x + 3, y + 3, w - 6, h - 6, 8, 8));

        // Inner ornate gold border
        g.setColor(GOLD_DARK);
        g.setStroke(new BasicStroke(2));
        g.draw(new RoundRectangle2D.Double(x + 7, y + 7, w - 14, h - 14, 6, 6));
        g.setColor(GOLD);
        g.setStroke(new BasicStroke(1));
        g.draw(new RoundRectangle2D.Double(x + 16, y + 20, w - 32, h - 40, 4, 4));

        // Top-left & bottom-right indices
        g.setColor(INK);
        g.setFont(new Font("Serif", Font.BOLD, 18));
        g.drawString("Q", x + 10, y + 24);
        drawSpade(g, x + 16, y + 35, 6, INK);
        g.drawString("Q", x + w - 24, y + h - 11);
        drawSpade(g, x + w - 17, y + h - 30, 6, INK);

        // Portrait background
        int px = x + 18, py = y + 22, pw = w - 36, ph = h - 44;
        g.setPaint(new GradientPaint(px, py, new Color(0x3D, 0x22, 0x5C), px, py + ph, new Color(0x1C, 0x0E, 0x2B)));
        g.fillRect(px, py, pw, ph);

        int cx = x + w / 2;
        // Queen shoulders / royal purple-gold gown
        g.setColor(new Color(0x6D, 0x2C, 0x8F));
        Polygon gown = new Polygon(
                new int[]{cx - 22, cx - 12, cx + 12, cx + 22},
                new int[]{py + ph, py + 42, py + 42, py + ph},
                4);
        g.fillPolygon(gown);
        g.setColor(GOLD);
        g.fillRect(cx - 5, py + 42, 10, ph - 42);
        g.setColor(GOLD_BRIGHT);
        g.fillRect(cx - 2, py + 42, 4, ph - 42);

        // Hair
        g.setColor(new Color(0x2A, 0x1D, 0x1A));
        g.fillOval(cx - 15, py + 15, 30, 32);

        // Face
        g.setColor(new Color(0xF6, 0xD3, 0xB4));
        g.fillOval(cx - 10, py + 20, 20, 22);
        // Eyes & subtle smile
        g.setColor(new Color(0x22, 0x1A, 0x28));
        g.fillRect(cx - 6, py + 28, 3, 3);
        g.fillRect(cx + 3, py + 28, 3, 3);
        g.setColor(RED_DARK);
        g.fillRect(cx - 3, py + 36, 6, 2);

        // Golden Crown
        Polygon crown = new Polygon(
                new int[]{cx - 12, cx - 14, cx - 7, cx, cx + 7, cx + 14, cx + 12},
                new int[]{py + 21, py + 9, py + 15, py + 5, py + 15, py + 9, py + 21},
                7);
        g.setColor(GOLD);
        g.fillPolygon(crown);
        g.setColor(GOLD_BRIGHT);
        g.drawPolygon(crown);
        // Crown gems
        g.setColor(RED);
        g.fillRect(cx - 2, py + 12, 4, 4);
        g.setColor(new Color(0x36, 0xC9, 0x7A));
        g.fillRect(cx - 9, py + 15, 3, 3);
        g.fillRect(cx + 6, py + 15, 3, 3);

        // Small spade emblem at gown chest
        drawSpade(g, cx, py + 56, 7, INK);

        drawSparkle(g, 14, 24, 6, GOLD_BRIGHT);
        drawSparkle(g, 114, 98, 6, GOLD_BRIGHT);

        g.dispose();
        return img;
    }

    private static BufferedImage generateChestIcon() {
        int s = 128;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = crispGraphics(img);

        // Warm golden inner glow radiating behind cards
        g.setColor(new Color(0xF5, 0xC8, 0x52, 50));
        g.fill(new Ellipse2D.Double(14, 14, 100, 74));

        // 4 fanned cards popping out of the chest
        AffineTransform old = g.getTransform();
        int[] angles = {-28, -10, 10, 28};
        Color[] cols = {INK, RED, RED, INK};
        int[] types = {0, 1, 2, 3}; // spade, heart, diamond, club
        for (int i = 0; i < 4; i++) {
            g.setTransform(old);
            g.translate(64 + (i - 1.5) * 14, 52);
            g.rotate(Math.toRadians(angles[i]));
            g.setColor(new Color(0x26, 0x1D, 0x16));
            g.fill(new RoundRectangle2D.Double(-15, -24, 30, 44, 5, 5));
            g.setColor(IVORY);
            g.fill(new RoundRectangle2D.Double(-13, -22, 26, 40, 4, 4));
            if (types[i] == 0) drawSpade(g, 0, -4, 7, cols[i]);
            else if (types[i] == 1) drawHeart(g, 0, -4, 7, cols[i]);
            else if (types[i] == 2) drawDiamond(g, 0, -4, 7, cols[i]);
            else drawClub(g, 0, -4, 7, cols[i]);
        }
        g.setTransform(old);

        // Drop shadow under chest
        g.setColor(new Color(0, 0, 0, 100));
        g.fill(new Ellipse2D.Double(18, 104, 92, 16));

        // Open lid tilted behind cards
        g.setColor(new Color(0x2C, 0x18, 0x0A));
        g.fill(new RoundRectangle2D.Double(18, 36, 92, 22, 6, 6));
        g.setPaint(new GradientPaint(18, 36, new Color(0x8C, 0x57, 0x2B), 18, 56, new Color(0x4E, 0x2E, 0x13)));
        g.fill(new RoundRectangle2D.Double(22, 40, 84, 15, 4, 4));

        // Chest main body (oak planks)
        g.setColor(new Color(0x2C, 0x18, 0x0A));
        g.fill(new RoundRectangle2D.Double(16, 56, 96, 56, 8, 8));
        g.setPaint(new GradientPaint(16, 58, new Color(0x9A, 0x62, 0x32), 16, 108, new Color(0x5B, 0x36, 0x18)));
        g.fill(new RoundRectangle2D.Double(20, 60, 88, 48, 5, 5));

        // Plank dividers
        g.setColor(new Color(0x3E, 0x24, 0x10));
        g.fillRect(20, 72, 88, 2);
        g.fillRect(20, 84, 88, 2);
        g.fillRect(20, 96, 88, 2);

        // Dark metal & gold bands
        g.setColor(GOLD_DARK);
        g.fillRect(20, 58, 88, 6);
        g.fillRect(20, 102, 88, 6);
        g.fillRect(30, 58, 10, 50);
        g.fillRect(88, 58, 10, 50);
        g.setColor(GOLD);
        g.fillRect(22, 60, 84, 2);
        g.fillRect(32, 60, 6, 46);
        g.fillRect(90, 60, 6, 46);

        // Gleaming gold lockplate
        g.setColor(GOLD_DARK);
        g.fill(new RoundRectangle2D.Double(54, 58, 20, 24, 4, 4));
        g.setColor(GOLD_BRIGHT);
        g.fill(new RoundRectangle2D.Double(56, 60, 16, 20, 3, 3));
        g.setColor(new Color(0x28, 0x1C, 0x0C));
        g.fillOval(61, 66, 6, 6);
        g.fillRect(63, 70, 2, 6);

        drawSparkle(g, 20, 24, 6, GOLD_BRIGHT);
        drawSparkle(g, 108, 20, 7, GOLD_BRIGHT);

        g.dispose();
        return img;
    }

    private static void drawCornerDiamond(Graphics2D g, int cx, int cy, int r, Color c) {
        g.setColor(c);
        g.fillPolygon(new int[]{cx, cx + r, cx, cx - r}, new int[]{cy - r, cy, cy + r, cy}, 4);
    }

    private static void drawSparkle(Graphics2D g, int cx, int cy, int r, Color c) {
        g.setColor(c);
        g.drawLine(cx - r, cy, cx + r, cy);
        g.drawLine(cx, cy - r, cx, cy + r);
        g.fillRect(cx - 1, cy - 1, 3, 3);
    }

    private static void drawDiamond(Graphics2D g, int cx, int cy, int r, Color c) {
        g.setColor(c);
        g.fillPolygon(new int[]{cx, cx + r, cx, cx - r}, new int[]{cy - r, cy, cy + r, cy}, 4);
    }

    private static void drawHeart(Graphics2D g, int cx, int cy, int r, Color c) {
        g.setColor(c);
        g.fillOval(cx - r, cy - r + 1, r + 1, r);
        g.fillOval(cx - 1, cy - r + 1, r + 1, r);
        g.fillPolygon(new int[]{cx - r, cx + r, cx}, new int[]{cy, cy, cy + r + 1}, 3);
    }

    private static void drawSpade(Graphics2D g, int cx, int cy, int r, Color c) {
        g.setColor(c);
        g.fillPolygon(new int[]{cx, cx - r, cx + r}, new int[]{cy - r - 1, cy + 1, cy + 1}, 3);
        g.fillOval(cx - r, cy - 2, r + 1, r);
        g.fillOval(cx - 1, cy - 2, r + 1, r);
        g.fillPolygon(new int[]{cx, cx - Math.max(2, r / 2), cx + Math.max(2, r / 2)},
                new int[]{cy, cy + r + 1, cy + r + 1}, 3);
    }

    private static void drawClub(Graphics2D g, int cx, int cy, int r, Color c) {
        g.setColor(c);
        int lr = Math.max(2, (int) Math.round(r * 0.56));
        g.fillOval(cx - lr, cy - r, lr * 2, lr * 2);
        g.fillOval(cx - r, cy - lr / 2, lr * 2, lr * 2);
        g.fillOval(cx + r - lr * 2, cy - lr / 2, lr * 2, lr * 2);
        g.fillPolygon(new int[]{cx, cx - Math.max(2, r / 2), cx + Math.max(2, r / 2)},
                new int[]{cy, cy + r + 1, cy + r + 1}, 3);
    }
}
