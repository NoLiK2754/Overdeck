import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * High-resolution (128x192) crisp playing-card generator for all 52 cards (2..A x 4 suits)
 * plus an ornate patterned card back. Designed for instant readability in 3D fans and UI.
 */
public class HdCardTextureGenerator {
    private static final int W = 128;
    private static final int H = 192;
    private static final String OUT_CARDS = "src/main/resources/assets/durakmod/textures/gui/cards";
    private static final String OUT_BACK = "src/main/resources/assets/durakmod/textures/gui/card_back.png";

    private static final Color PAPER = new Color(0xFA, 0xF7, 0xF0);
    private static final Color PAPER_SHADE = new Color(0xEE, 0xE7, 0xD8);
    private static final Color OUTLINE = new Color(0x26, 0x22, 0x1E);
    private static final Color RED = new Color(0xC9, 0x18, 0x23);
    private static final Color RED_DARK = new Color(0x8E, 0x10, 0x18);
    private static final Color BLACK = new Color(0x15, 0x17, 0x1C);
    private static final Color BLACK_SOFT = new Color(0x2C, 0x31, 0x3C);
    private static final Color GOLD = new Color(0xD4, 0xA2, 0x3C);
    private static final Color GOLD_HI = new Color(0xF6, 0xDC, 0x86);
    private static final Color GOLD_DK = new Color(0x86, 0x60, 0x1A);
    private static final Color ROYAL_BLUE = new Color(0x24, 0x45, 0x7A);
    private static final Color ROYAL_CRIMSON = new Color(0x8B, 0x1E, 0x2B);
    private static final Color ROYAL_PURPLE = new Color(0x3B, 0x1B, 0x5A);
    private static final Color AMETHYST = new Color(0xB3, 0x6B, 0xF5);

    private static final String[] SUITS = {"hearts", "diamonds", "clubs", "spades"};
    private static final String[] RANKS = {"2", "3", "4", "5", "6", "7", "8", "9", "10", "jack", "queen", "king", "ace"};
    private static final String[] LABELS = {"2", "3", "4", "5", "6", "7", "8", "9", "10", "В", "Д", "К", "Т"};

    public static void main(String[] args) throws IOException {
        new File(OUT_CARDS).mkdirs();
        int count = 0;
        for (String suit : SUITS) {
            for (int r = 0; r < RANKS.length; r++) {
                BufferedImage img = generateCard(suit, RANKS[r], LABELS[r]);
                ImageIO.write(img, "PNG", new File(OUT_CARDS + "/" + suit + "_" + RANKS[r] + ".png"));
                count++;
            }
        }
        // Default card_back.png (golden question-mark design) is owned by IconAndMysteryCardGenerator.
        System.out.println("Generated " + count + " HD cards (" + W + "x" + H + ")!");
    }

    private static Graphics2D createG2(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    private static BufferedImage createBaseCard() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = createG2(img);
        RoundRectangle2D outer = new RoundRectangle2D.Float(1, 1, W - 2, H - 2, 16, 16);
        g.setColor(PAPER);
        g.fill(outer);

        // Subtle inner edge bevel
        g.setColor(PAPER_SHADE);
        g.setStroke(new BasicStroke(2.0f));
        g.draw(new RoundRectangle2D.Float(4, 4, W - 8, H - 8, 12, 12));

        // Crisp dark outline separating cards in stacks and fans
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(2.6f));
        g.draw(outer);
        g.dispose();
        return img;
    }

    private static BufferedImage generateCard(String suit, String rank, String label) {
        BufferedImage img = createBaseCard();
        Graphics2D g = createG2(img);
        boolean red = suit.equals("hearts") || suit.equals("diamonds");
        Color fg = red ? RED : BLACK;
        Color fgDark = red ? RED_DARK : BLACK_SOFT;

        // Special accent border for Queen of Spades
        if (suit.equals("spades") && rank.equals("queen")) {
            g.setColor(ROYAL_PURPLE);
            g.setStroke(new BasicStroke(4.0f));
            g.draw(new RoundRectangle2D.Float(5, 5, W - 10, H - 10, 12, 12));
            g.setColor(GOLD);
            g.setStroke(new BasicStroke(1.8f));
            g.draw(new RoundRectangle2D.Float(8, 8, W - 16, H - 16, 10, 10));
        }

        // Bold, high-contrast corner indices (top-left + 180-deg bottom-right)
        drawCornerIndex(g, suit, rank, label, fg);
        AffineTransform old = g.getTransform();
        g.rotate(Math.PI, W / 2.0, H / 2.0);
        drawCornerIndex(g, suit, rank, label, fg);
        g.setTransform(old);

        // Center artwork
        switch (rank) {
            case "ace" -> drawAce(g, suit, fg, fgDark);
            case "jack", "queen", "king" -> drawCourt(g, suit, rank, fg, red);
            default -> drawPips(g, suit, Integer.parseInt(rank), fg, fgDark);
        }

        g.dispose();
        return img;
    }

    private static void drawCornerIndex(Graphics2D g, String suit, String rank, String label, Color fg) {
        g.setColor(fg);
        int fontSize = rank.equals("10") ? 28 : 34;
        Font font = new Font("SansSerif", Font.BOLD, fontSize);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();

        // Occupy ~24-28% width in upper-left corner with crisp margin
        int boxCenterX = rank.equals("10") ? 24 : 21;
        int tx = boxCenterX - fm.stringWidth(label) / 2;
        if (rank.equals("10")) {
            AffineTransform saved = g.getTransform();
            g.translate(tx, 34);
            g.scale(0.84, 1.0);
            g.drawString(label, 0, 0);
            g.setTransform(saved);
        } else {
            g.drawString(label, tx, 36);
        }

        // Distinguish 6 and 9 unmistakably with a crisp horizontal bar beneath the digit
        if (rank.equals("6") || rank.equals("9")) {
            g.fillRoundRect(boxCenterX - 9, 39, 18, 3, 2, 2);
        }

        // Large crisp suit emblem directly under the rank
        drawSuit(g, suit, boxCenterX, rank.equals("6") || rank.equals("9") ? 55 : 52, 20, fg);
    }

    private static void drawPips(Graphics2D g, String suit, int count, Color fg, Color fgDark) {
        float lx = 44, mx = 64, rx = 84;
        float top = 46, mid = 96, bot = 146;
        float q1 = 71, q3 = 121;
        float t1 = 62, t2 = 96, t3 = 130;

        float[][] pts = switch (count) {
            case 2 -> new float[][]{{mx, top, 0}, {mx, bot, 1}};
            case 3 -> new float[][]{{mx, top, 0}, {mx, mid, 0}, {mx, bot, 1}};
            case 4 -> new float[][]{{lx, top, 0}, {rx, top, 0}, {lx, bot, 1}, {rx, bot, 1}};
            case 5 -> new float[][]{{lx, top, 0}, {rx, top, 0}, {mx, mid, 0}, {lx, bot, 1}, {rx, bot, 1}};
            case 6 -> new float[][]{{lx, top, 0}, {rx, top, 0}, {lx, mid, 0}, {rx, mid, 0}, {lx, bot, 1}, {rx, bot, 1}};
            case 7 -> new float[][]{{lx, top, 0}, {rx, top, 0}, {mx, q1, 0}, {lx, mid, 0}, {rx, mid, 0}, {lx, bot, 1}, {rx, bot, 1}};
            case 8 -> new float[][]{{lx, top, 0}, {rx, top, 0}, {mx, q1, 0}, {lx, mid, 0}, {rx, mid, 0}, {mx, q3, 1}, {lx, bot, 1}, {rx, bot, 1}};
            case 9 -> new float[][]{{lx, 42, 0}, {rx, 42, 0}, {lx, 78, 0}, {rx, 78, 0}, {mx, mid, 0}, {lx, 114, 1}, {rx, 114, 1}, {lx, 150, 1}, {rx, 150, 1}};
            default -> new float[][]{{lx, 42, 0}, {rx, 42, 0}, {mx, t1, 0}, {lx, 78, 0}, {rx, 78, 0}, {lx, 114, 1}, {rx, 114, 1}, {mx, t3, 1}, {lx, 150, 1}, {rx, 150, 1}};
        };

        float pipSize = count >= 9 ? 23 : 26;
        for (float[] p : pts) {
            AffineTransform saved = g.getTransform();
            if (p[2] == 1) {
                g.rotate(Math.PI, p[0], p[1]);
            }
            drawSuit(g, suit, p[0] + 1.2f, p[1] + 1.2f, pipSize, new Color(0, 0, 0, 28));
            drawSuit(g, suit, p[0], p[1], pipSize, fg);
            g.setTransform(saved);
        }
    }

    private static void drawAce(Graphics2D g, String suit, Color fg, Color fgDark) {
        g.setColor(new Color(0xF2, 0xEC, 0xDF));
        g.fillOval(34, 66, 60, 60);
        g.setColor(GOLD);
        g.setStroke(new BasicStroke(2.2f));
        g.drawOval(34, 66, 60, 60);
        drawSuit(g, suit, 64, 96, 54, fgDark);
        drawSuit(g, suit, 64, 95, 50, fg);
    }

    private static void drawCourt(Graphics2D g, String suit, String rank, Color fg, boolean red) {
        boolean isQueenOfSpades = suit.equals("spades") && rank.equals("queen");
        int fx = 33, fy = 36, fw = W - 66, fh = H - 72;

        // Ornate court frame
        g.setColor(isQueenOfSpades ? new Color(0x2B, 0x16, 0x42) : (red ? new Color(0xFA, 0xE8, 0xE4) : new Color(0xE8, 0xEC, 0xF4)));
        g.fillRoundRect(fx, fy, fw, fh, 8, 8);
        g.setColor(isQueenOfSpades ? GOLD_HI : GOLD_DK);
        g.setStroke(new BasicStroke(2.6f));
        g.drawRoundRect(fx, fy, fw, fh, 8, 8);

        // Robe & shoulders
        Color robe = isQueenOfSpades ? ROYAL_PURPLE : (red ? ROYAL_CRIMSON : ROYAL_BLUE);
        g.setColor(robe);
        g.fillRoundRect(41, 108, 46, 44, 14, 14);
        g.setColor(isQueenOfSpades ? GOLD : OUTLINE);
        g.setStroke(new BasicStroke(2.0f));
        g.drawRoundRect(41, 108, 46, 44, 14, 14);

        // Gold sash
        g.setColor(GOLD);
        g.setStroke(new BasicStroke(4.0f));
        g.drawLine(45, 114, 83, 148);
        g.setColor(GOLD_HI);
        g.setStroke(new BasicStroke(1.5f));
        g.drawLine(46, 113, 84, 147);

        // Portrait face
        g.setColor(new Color(0xF5, 0xCE, 0xA8));
        g.fillOval(50, 74, 28, 34);
        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(2.0f));
        g.drawOval(50, 74, 28, 34);

        // Eyes
        g.setColor(BLACK);
        g.fillOval(57, 87, 4, 5);
        g.fillOval(67, 87, 4, 5);

        if (rank.equals("jack")) {
            g.setColor(robe);
            g.fillRoundRect(46, 62, 36, 16, 8, 8);
            g.setColor(GOLD);
            g.fillRect(48, 72, 32, 5);
            // Feather
            g.setColor(fg);
            g.fillOval(76, 48, 12, 22);
        } else if (rank.equals("queen")) {
            // Flowing hair
            g.setColor(isQueenOfSpades ? new Color(0x18, 0x10, 0x26) : new Color(0xA6, 0x6B, 0x2C));
            g.fillRoundRect(46, 72, 8, 38, 6, 6);
            g.fillRoundRect(74, 72, 8, 38, 6, 6);

            // Crown
            Polygon crown = new Polygon(
                    new int[]{48, 46, 56, 64, 72, 82, 80},
                    new int[]{74, 56, 65, 50, 65, 56, 74}, 7);
            g.setColor(isQueenOfSpades ? GOLD_HI : GOLD);
            g.fillPolygon(crown);
            g.setColor(GOLD_DK);
            g.setStroke(new BasicStroke(1.8f));
            g.drawPolygon(crown);
            // Jewel
            g.setColor(isQueenOfSpades ? AMETHYST : fg);
            g.fillOval(60, 61, 8, 8);
            // Lips
            g.setColor(isQueenOfSpades ? new Color(0xC9, 0x2A, 0x6A) : RED);
            g.fillRoundRect(59, 98, 10, 4, 3, 3);
        } else {
            // King crown + beard
            Polygon crown = new Polygon(
                    new int[]{46, 46, 55, 64, 73, 82, 82},
                    new int[]{76, 52, 62, 48, 62, 52, 76}, 7);
            g.setColor(GOLD);
            g.fillPolygon(crown);
            g.setColor(GOLD_DK);
            g.setStroke(new BasicStroke(1.8f));
            g.drawPolygon(crown);
            g.setColor(fg);
            g.fillOval(60, 62, 8, 8);
            g.setColor(new Color(0x5E, 0x42, 0x2E));
            g.fillArc(51, 92, 26, 20, 180, 180);
        }

        // Accent suit emblem inside court frame
        drawSuit(g, suit, 64, 134, 18, isQueenOfSpades ? GOLD_HI : fg);
        if (isQueenOfSpades) {
            drawSuit(g, suit, 64, 134, 13, BLACK);
        }
    }

    private static void drawSuit(Graphics2D g, String suit, float cx, float cy, float size, Color color) {
        g.setColor(color);
        float s = size * 0.5f;
        switch (suit) {
            case "hearts" -> {
                Path2D p = new Path2D.Float();
                p.moveTo(cx, cy + s);
                p.curveTo(cx - s * 1.15f, cy + s * 0.2f, cx - s * 1.1f, cy - s * 0.95f, cx, cy - s * 0.3f);
                p.curveTo(cx + s * 1.1f, cy - s * 0.95f, cx + s * 1.15f, cy + s * 0.2f, cx, cy + s);
                p.closePath();
                g.fill(p);
            }
            case "diamonds" -> {
                Path2D p = new Path2D.Float();
                p.moveTo(cx, cy - s * 1.08f);
                p.lineTo(cx + s * 0.86f, cy);
                p.lineTo(cx, cy + s * 1.08f);
                p.lineTo(cx - s * 0.86f, cy);
                p.closePath();
                g.fill(p);
            }
            case "spades" -> {
                Path2D p = new Path2D.Float();
                p.moveTo(cx, cy - s * 1.05f);
                p.curveTo(cx - s * 1.12f, cy - s * 0.1f, cx - s * 1.1f, cy + s * 0.65f, cx - s * 0.18f, cy + s * 0.42f);
                p.lineTo(cx - s * 0.36f, cy + s);
                p.lineTo(cx + s * 0.36f, cy + s);
                p.lineTo(cx + s * 0.18f, cy + s * 0.42f);
                p.curveTo(cx + s * 1.1f, cy + s * 0.65f, cx + s * 1.12f, cy - s * 0.1f, cx, cy - s * 1.05f);
                p.closePath();
                g.fill(p);
            }
            case "clubs" -> {
                float r = s * 0.48f;
                g.fill(new Ellipse2D.Float(cx - r, cy - s * 0.95f, r * 2, r * 2));
                g.fill(new Ellipse2D.Float(cx - s * 0.88f, cy - s * 0.22f, r * 2, r * 2));
                g.fill(new Ellipse2D.Float(cx + s * 0.88f - r * 2, cy - s * 0.22f, r * 2, r * 2));
                g.fill(new Ellipse2D.Float(cx - r * 0.6f, cy - r * 0.3f, r * 1.2f, r * 1.2f));
                Path2D stem = new Path2D.Float();
                stem.moveTo(cx - s * 0.14f, cy + s * 0.18f);
                stem.lineTo(cx - s * 0.34f, cy + s);
                stem.lineTo(cx + s * 0.34f, cy + s);
                stem.lineTo(cx + s * 0.14f, cy + s * 0.18f);
                stem.closePath();
                g.fill(stem);
            }
        }
    }

    private static BufferedImage generateCardBack() {
        BufferedImage img = createBaseCard();
        Graphics2D g = createG2(img);

        // Deep emerald-royal diamond patterned back with gold borders
        RoundRectangle2D inner = new RoundRectangle2D.Float(10, 10, W - 20, H - 20, 10, 10);
        g.setColor(new Color(0x16, 0x3D, 0x2B));
        g.fill(inner);
        g.setClip(inner);

        g.setColor(new Color(0x1F, 0x52, 0x39));
        g.setStroke(new BasicStroke(2.2f));
        for (int i = -H; i < W + H; i += 14) {
            g.drawLine(i, 0, i + H, H);
            g.drawLine(i, H, i + H, 0);
        }
        g.setClip(null);

        g.setColor(GOLD);
        g.setStroke(new BasicStroke(3.0f));
        g.draw(inner);
        g.setColor(GOLD_HI);
        g.setStroke(new BasicStroke(1.4f));
        g.draw(new RoundRectangle2D.Float(15, 15, W - 30, H - 30, 8, 8));

        // Center golden crest
        g.setColor(new Color(0x10, 0x2A, 0x1D));
        g.fillOval(42, 74, 44, 44);
        g.setColor(GOLD_HI);
        g.setStroke(new BasicStroke(2.5f));
        g.drawOval(42, 74, 44, 44);
        drawSuit(g, "spades", 64, 96, 22, GOLD_HI);

        g.dispose();
        return img;
    }
}
