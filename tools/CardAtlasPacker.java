import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Packs per-deck 128x192 playing-card PNGs into single 8x7 (1024x1344) sprite atlases
 * (and optional *_emissive.png atlases) so all 3D and 2D cards of a deck render with a single
 * OpenGL texture bind instead of 53-106 individual textures.
 *
 * Slot order (0..54):
 *   0..51 : suit.ordinal() * 13 + rank.ordinal()
 *           suits = [hearts, diamonds, clubs, spades]
 *           ranks = [2, 3, 4, 5, 6, 7, 8, 9, 10, jack, queen, king, ace]
 *   52    : card_back
 *   53    : joker_black (optional)
 *   54    : joker_red   (optional)
 *
 * Usage:
 *   javac tools/CardAtlasPacker.java && java -cp tools CardAtlasPacker [pack|unpack]
 */
public final class CardAtlasPacker {
    public static final int COLS = 8;
    public static final int ROWS = 7;
    public static final int CELL_W = 128;
    public static final int CELL_H = 192;
    public static final int ATLAS_W = COLS * CELL_W; // 1024
    public static final int ATLAS_H = ROWS * CELL_H; // 1344

    private static final String[] SUITS = {"hearts", "diamonds", "clubs", "spades"};
    private static final String[] RANKS = {"2", "3", "4", "5", "6", "7", "8", "9", "10", "jack", "queen", "king", "ace"};

    private static final Path GUI_ROOT = Path.of("src/main/resources/assets/overdeck/textures/gui");
    private static final Path ATLAS_DIR = GUI_ROOT.resolve("atlases");

    public static void main(String[] args) throws IOException {
        String mode = args.length > 0 ? args[0] : "pack";
        if ("unpack".equalsIgnoreCase(mode)) {
            unpackDeck("classic", GUI_ROOT.resolve("cards"), GUI_ROOT.resolve("card_back.png"), false);
            unpackDeck("obsidian", GUI_ROOT.resolve("decks/obsidian"), GUI_ROOT.resolve("decks/obsidian/card_back.png"), true);
            unpackDeck("gemstone", GUI_ROOT.resolve("decks/gemstone"), GUI_ROOT.resolve("decks/gemstone/card_back.png"), true);
            unpackDeck("error", GUI_ROOT.resolve("decks/error"), GUI_ROOT.resolve("decks/error/card_back.png"), true);
        } else {
            Files.createDirectories(ATLAS_DIR);
            packDeck("classic", GUI_ROOT.resolve("cards"), GUI_ROOT.resolve("card_back.png"), false);
            packDeck("obsidian", GUI_ROOT.resolve("decks/obsidian"), GUI_ROOT.resolve("decks/obsidian/card_back.png"), true);
            packDeck("gemstone", GUI_ROOT.resolve("decks/gemstone"), GUI_ROOT.resolve("decks/gemstone/card_back.png"), true);
            packDeck("error", GUI_ROOT.resolve("decks/error"), GUI_ROOT.resolve("decks/error/card_back.png"), true);
        }
    }

    private static void packDeck(String id, Path cardsDir, Path backFile, boolean hasEmissive) throws IOException {
        BufferedImage diffuse = new BufferedImage(ATLAS_W, ATLAS_H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gd = diffuse.createGraphics();
        BufferedImage emissive = hasEmissive ? new BufferedImage(ATLAS_W, ATLAS_H, BufferedImage.TYPE_INT_ARGB) : null;
        Graphics2D ge = emissive != null ? emissive.createGraphics() : null;

        int packed = 0;
        for (int s = 0; s < SUITS.length; s++) {
            for (int r = 0; r < RANKS.length; r++) {
                int idx = s * RANKS.length + r;
                String base = SUITS[s] + "_" + RANKS[r];
                drawCell(gd, cardsDir.resolve(base + ".png"), idx, true);
                if (ge != null) {
                    drawCell(ge, cardsDir.resolve(base + "_emissive.png"), idx, true);
                }
                packed++;
            }
        }
        drawCell(gd, backFile, 52, true);
        if (ge != null) {
            Path backEm = backFile.resolveSibling(backFile.getFileName().toString().replace(".png", "_emissive.png"));
            drawCell(ge, backEm, 52, true);
        }
        packed++;

        drawCell(gd, cardsDir.resolve("joker_black.png"), 53, false);
        drawCell(gd, cardsDir.resolve("joker_red.png"), 54, false);
        if (ge != null) {
            drawCell(ge, cardsDir.resolve("joker_black_emissive.png"), 53, false);
            drawCell(ge, cardsDir.resolve("joker_red_emissive.png"), 54, false);
        }

        gd.dispose();
        Path outDiff = ATLAS_DIR.resolve(id + ".png");
        ImageIO.write(diffuse, "PNG", outDiff.toFile());
        System.out.printf("Packed %s (%d cards) -> %s (%.1f KB)%n",
                id, packed, outDiff, Files.size(outDiff) / 1024.0);

        if (ge != null && emissive != null) {
            ge.dispose();
            Path outEm = ATLAS_DIR.resolve(id + "_emissive.png");
            ImageIO.write(emissive, "PNG", outEm.toFile());
            System.out.printf("Packed %s emissive -> %s (%.1f KB)%n",
                    id, outEm, Files.size(outEm) / 1024.0);
        }
    }

    private static void drawCell(Graphics2D g, Path src, int index, boolean required) throws IOException {
        if (!Files.isRegularFile(src)) {
            if (required) {
                throw new IOException("Missing required card texture: " + src);
            }
            return;
        }
        BufferedImage img = ImageIO.read(src.toFile());
        if (img == null) {
            throw new IOException("Failed to decode PNG: " + src);
        }
        int col = index % COLS;
        int row = index / COLS;
        g.drawImage(img, col * CELL_W, row * CELL_H, CELL_W, CELL_H, null);
    }

    private static void unpackDeck(String id, Path cardsDir, Path backFile, boolean hasEmissive) throws IOException {
        Files.createDirectories(cardsDir);
        unpackSheet(ATLAS_DIR.resolve(id + ".png"), cardsDir, backFile, "");
        if (hasEmissive) {
            Path backEm = backFile.resolveSibling(backFile.getFileName().toString().replace(".png", "_emissive.png"));
            unpackSheet(ATLAS_DIR.resolve(id + "_emissive.png"), cardsDir, backEm, "_emissive");
        }
    }

    private static void unpackSheet(Path atlasPath, Path cardsDir, Path backFile, String suffix) throws IOException {
        BufferedImage sheet = ImageIO.read(atlasPath.toFile());
        for (int s = 0; s < SUITS.length; s++) {
            for (int r = 0; r < RANKS.length; r++) {
                int idx = s * RANKS.length + r;
                writeCell(sheet, idx, cardsDir.resolve(SUITS[s] + "_" + RANKS[r] + suffix + ".png"));
            }
        }
        writeCell(sheet, 52, backFile);
        writeCell(sheet, 53, cardsDir.resolve("joker_black" + suffix + ".png"));
        writeCell(sheet, 54, cardsDir.resolve("joker_red" + suffix + ".png"));
    }

    private static void writeCell(BufferedImage sheet, int index, Path out) throws IOException {
        int col = index % COLS;
        int row = index / COLS;
        BufferedImage cell = sheet.getSubimage(col * CELL_W, row * CELL_H, CELL_W, CELL_H);
        ImageIO.write(cell, "PNG", out.toFile());
    }
}
