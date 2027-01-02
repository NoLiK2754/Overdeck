import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.Random;

/**
 * Standalone Java 21 pixel-art texture generator for Overdeck.
 * Generates:
 *  - All 36 playing cards (44x64) with crisp, symmetric, classic playing-card suit silhouettes
 *  - Classic patterned card back (44x64)
 *  - 4 large trump suit emblems (24x24)
 *  - 4 vanilla-styled block textures (16x16) for table and chair
 */
public class TextureGenerator {

    private static final String BASE_TEX_DIR = "src/main/resources/assets/overdeck/textures";

    private static final int CARD_W = 44;
    private static final int CARD_H = 64;

    private static final int C_TRANSPARENT = 0x00000000;
    private static final int C_OUTLINE = 0xFF261D16;
    private static final int C_PAPER = 0xFFF7F1E1;
    private static final int C_PAPER_HI = 0xFFFFFDF7;
    private static final int C_PAPER_SH = 0xFFE3D8BE;
    private static final int C_FRAME_GOLD = 0xFFCFA24A;
    private static final int C_FRAME_GOLD_DK = 0xFF8F6924;
    private static final int C_FRAME_GOLD_HI = 0xFFF3D578;

    private static final int C_RED = 0xFFC9242B;
    private static final int C_RED_DK = 0xFF8A1318;
    private static final int C_RED_HI = 0xFFEB5258;

    private static final int C_BLK = 0xFF1E222B;
    private static final int C_BLK_DK = 0xFF0D0F14;
    private static final int C_BLK_HI = 0xFF474E61;

    private static final int C_ROYAL_BLUE = 0xFF284B8C;
    private static final int C_ROYAL_CRIMSON = 0xFF8A1E29;
    private static final int C_STEEL = 0xFF9EA8B8;
    private static final int C_STEEL_DK = 0xFF5D6573;

    // 5x7 crisp bitmap glyphs (Cyrillic В, Д, К, Т + digits 6..10)
    private static final Map<String, String[]> GLYPHS = Map.of(
            "6", new String[]{
                    ".###.",
                    "#....",
                    "####.",
                    "#...#",
                    "#...#",
                    "#...#",
                    ".###."
            },
            "7", new String[]{
                    "#####",
                    "....#",
                    "...#.",
                    "..#..",
                    "..#..",
                    ".#...",
                    ".#..."
            },
            "8", new String[]{
                    ".###.",
                    "#...#",
                    "#...#",
                    ".###.",
                    "#...#",
                    "#...#",
                    ".###."
            },
            "9", new String[]{
                    ".###.",
                    "#...#",
                    "#...#",
                    ".####",
                    "....#",
                    "...#.",
                    ".##.."
            },
            "10", new String[]{
                    ".#..###.",
                    "##.#...#",
                    ".#.#...#",
                    ".#.#...#",
                    ".#.#...#",
                    ".#.#...#",
                    "###.###."
            },
            "jack", new String[]{
                    "####.",
                    "#...#",
                    "#...#",
                    "####.",
                    "#...#",
                    "#...#",
                    "####."
            },
            "queen", new String[]{
                    "..###..",
                    ".#...#.",
                    ".#...#.",
                    ".#...#.",
                    ".#...#.",
                    "#######",
                    "#.....#"
            },
            "king", new String[]{
                    "#...#",
                    "#..#.",
                    "#.#..",
                    "##...",
                    "#.#..",
                    "#..#.",
                    "#...#"
            },
            "ace", new String[]{
                    "#####",
                    "..#..",
                    "..#..",
                    "..#..",
                    "..#..",
                    "..#..",
                    "..#.."
            }
    );

    // 7x7 crisp corner & court-card mini suits (true rounded 3-leaf clover on clubs!)
    private static final Map<String, String[]> SUIT_MINI = Map.of(
            "hearts", new String[]{
                    ".##.##.",
                    "#######",
                    "#######",
                    ".#####.",
                    "..###..",
                    "...#...",
                    "......."
            },
            "diamonds", new String[]{
                    "...#...",
                    "..###..",
                    ".#####.",
                    "#######",
                    ".#####.",
                    "..###..",
                    "...#..."
            },
            "clubs", new String[]{
                    "..###..",
                    "..###..",
                    "...#...",
                    ".#####.",
                    "#######",
                    "...#...",
                    "..###.."
            },
            "spades", new String[]{
                    "...#...",
                    "..###..",
                    ".#####.",
                    "#######",
                    "#######",
                    "...#...",
                    "..###.."
            }
    );

    // 9x9 crisp number-card pips (distinct 3-leaf clover silhouette on clubs, clean spacing!)
    private static final Map<String, String[]> SUIT_PIP = Map.of(
            "hearts", new String[]{
                    ".##...##.",
                    "####.####",
                    "#########",
                    "#########",
                    ".#######.",
                    "..#####..",
                    "...###...",
                    "....#....",
                    "........."
            },
            "diamonds", new String[]{
                    "....#....",
                    "...###...",
                    "..#####..",
                    ".#######.",
                    "#########",
                    ".#######.",
                    "..#####..",
                    "...###...",
                    "....#...."
            },
            "clubs", new String[]{
                    "...###...",
                    "..#####..",
                    "...###...",
                    ".#######.",
                    "#########",
                    "#########",
                    ".##.#.##.",
                    "....#....",
                    "..#####.."
            },
            "spades", new String[]{
                    "....#....",
                    "...###...",
                    "..#####..",
                    ".#######.",
                    "#########",
                    "#########",
                    ".###.###.",
                    "....#....",
                    "..#####.."
            }
    );

    // 17x17 grand emblems for Aces and HUD suit icons (classic playing-card geometry)
    private static final Map<String, String[]> SUIT_LARGE = Map.of(
            "hearts", new String[]{
                    "..#####...#####..",
                    ".#######.#######.",
                    "#################",
                    "#################",
                    "#################",
                    "#################",
                    ".###############.",
                    "..#############..",
                    "...###########...",
                    "....#########....",
                    ".....#######.....",
                    "......#####......",
                    ".......###.......",
                    "........#........",
                    ".................",
                    ".................",
                    "................."
            },
            "diamonds", new String[]{
                    "........#........",
                    ".......###.......",
                    "......#####......",
                    ".....#######.....",
                    "....#########....",
                    "...###########...",
                    "..#############..",
                    ".###############.",
                    "#################",
                    ".###############.",
                    "..#############..",
                    "...###########...",
                    "....#########....",
                    ".....#######.....",
                    "......#####......",
                    ".......###.......",
                    "........#........"
            },
            "clubs", new String[]{
                    "......#####......",
                    ".....#######.....",
                    "....#########....",
                    "....#########....",
                    ".....#######.....",
                    "......#####......",
                    ".......###.......",
                    ".###############.",
                    "#################",
                    "#################",
                    "#################",
                    ".#####.###.#####.",
                    "..###..###..###..",
                    ".......###.......",
                    "......#####......",
                    ".....#######.....",
                    "....#########...."
            },
            "spades", new String[]{
                    "........#........",
                    ".......###.......",
                    "......#####......",
                    ".....#######.....",
                    "....#########....",
                    "...###########...",
                    "..#############..",
                    ".###############.",
                    "#################",
                    "#################",
                    "#################",
                    ".###############.",
                    "..#####.#.#####..",
                    ".......###.......",
                    "......#####......",
                    ".....#######.....",
                    "....#########...."
            }
    );

    // 5x5 tiny crest for court cards only
    private static final Map<String, String[]> SUIT_TINY = Map.of(
            "hearts", new String[]{
                    ".#.#.",
                    "#####",
                    "#####",
                    ".###.",
                    "..#.."
            },
            "diamonds", new String[]{
                    "..#..",
                    ".###.",
                    "#####",
                    ".###.",
                    "..#.."
            },
            "clubs", new String[]{
                    "..#..",
                    ".###.",
                    "#####",
                    "#####",
                    "..#.."
            },
            "spades", new String[]{
                    "..#..",
                    ".###.",
                    "#####",
                    "#####",
                    "..#.."
            }
    );

    public static void main(String[] args) throws IOException {
        for (String arg : args) {
            if ("--round-table-top".equals(arg)) {
                savePng(generateRoundTableTop(), BASE_TEX_DIR + "/block/card_table_round_top.png");
                System.out.println("Regenerated card_table_round_top.png successfully!");
                return;
            }
            if ("--oval-table-top".equals(arg)) {
                savePng(generateOvalTableTop(), BASE_TEX_DIR + "/block/card_table_oval_top.png");
                System.out.println("Generated card_table_oval_top.png (240x144) successfully!");
                return;
            }
            if ("--suit-tints".equals(arg)) {
                for (String suit : new String[]{"hearts", "diamonds", "clubs", "spades"}) {
                    savePng(generateTintableSuitIcon(suit), BASE_TEX_DIR + "/gui/suits/" + suit + "_tint.png");
                }
                System.out.println("Generated tintable suit icons successfully!");
                return;
            }
            if ("--chips".equals(arg)) {
                generateAllChipTextures();
                System.out.println("Generated 5 casino chip textures successfully!");
                return;
            }
            if ("--game-icons".equals(arg)) {
                generateAllGameIcons64();
                System.out.println("Generated 5 crisp 64x64 game showcase icons successfully!");
                return;
            }
        }
        String[] suits = {"hearts", "diamonds", "clubs", "spades"};
        String[] ranks = {"6", "7", "8", "9", "10", "jack", "queen", "king", "ace"};

        int count = 0;
        for (String suit : suits) {
            for (String rank : ranks) {
                BufferedImage card = generateCard(suit, rank);
                savePng(card, BASE_TEX_DIR + "/gui/cards/" + suit + "_" + rank + ".png");
                count++;
            }
            BufferedImage suitIcon = generateSuitIcon(suit);
            savePng(suitIcon, BASE_TEX_DIR + "/gui/suits/" + suit + ".png");
            BufferedImage tintSuitIcon = generateTintableSuitIcon(suit);
            savePng(tintSuitIcon, BASE_TEX_DIR + "/gui/suits/" + suit + "_tint.png");
        }

        savePng(generateCardBack(), BASE_TEX_DIR + "/gui/card_back.png");
        savePng(generateTableTop(), BASE_TEX_DIR + "/block/card_table_top.png");
        savePng(generateRoundTableTop(), BASE_TEX_DIR + "/block/card_table_round_top.png");
        savePng(generateOvalTableTop(), BASE_TEX_DIR + "/block/card_table_oval_top.png");
        savePng(generateTableSide(), BASE_TEX_DIR + "/block/card_table_side.png");
        savePng(generateTableLeg(), BASE_TEX_DIR + "/block/card_table_leg.png");
        savePng(generateChairWood(), BASE_TEX_DIR + "/block/card_chair_wood.png");
        savePng(generateChairCushion(), BASE_TEX_DIR + "/block/card_chair_cushion.png");
        savePng(generateGarlandGlow(), BASE_TEX_DIR + "/block/garland_glow.png");
        generateRadioTextures();

        for (int level = 1; level <= 9; level++) {
            savePng(generateEpoletIcon(level), BASE_TEX_DIR + "/gui/epolets/epolet_" + level + ".png");
        }

        System.out.println("Generated " + count + " cards, card_back, 4 suit icons, 10 block textures, and 9 epaulet icons successfully!");
    }

    private static BufferedImage createCardBase() {
        BufferedImage img = new BufferedImage(CARD_W, CARD_H, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < CARD_H; y++) {
            for (int x = 0; x < CARD_W; x++) {
                boolean corner = (x == 0 && y == 0) || (x == 1 && y == 0) || (x == 0 && y == 1)
                        || (x == CARD_W - 1 && y == 0) || (x == CARD_W - 2 && y == 0) || (x == CARD_W - 1 && y == 1)
                        || (x == 0 && y == CARD_H - 1) || (x == 1 && y == CARD_H - 1) || (x == 0 && y == CARD_H - 2)
                        || (x == CARD_W - 1 && y == CARD_H - 1) || (x == CARD_W - 2 && y == CARD_H - 1) || (x == CARD_W - 1 && y == CARD_H - 2);
                if (corner) {
                    img.setRGB(x, y, C_TRANSPARENT);
                    continue;
                }
                boolean edge = x == 0 || y == 0 || x == CARD_W - 1 || y == CARD_H - 1
                        || (x == 1 && y == 1) || (x == CARD_W - 2 && y == 1)
                        || (x == 1 && y == CARD_H - 2) || (x == CARD_W - 2 && y == CARD_H - 2);
                if (edge) {
                    img.setRGB(x, y, C_OUTLINE);
                } else if (x == 1 || y == 1) {
                    img.setRGB(x, y, C_PAPER_HI);
                } else if (x == CARD_W - 2 || y == CARD_H - 2) {
                    img.setRGB(x, y, C_PAPER_SH);
                } else {
                    int col = ((x * 7 + y * 13) % 19 == 0) ? 0xFFF3ECDA : C_PAPER;
                    img.setRGB(x, y, col);
                }
            }
        }
        return img;
    }

    private static BufferedImage generateCard(String suit, String rank) {
        BufferedImage img = createCardBase();
        boolean red = suit.equals("hearts") || suit.equals("diamonds");
        int mainColor = red ? C_RED : C_BLK;
        int darkColor = red ? C_RED_DK : C_BLK_DK;
        int hiColor = red ? C_RED_HI : C_BLK_HI;

        // Top-left index & crisp mini suit (use 9x9 SUIT_PIP for clubs so it looks unmistakably like a 3-leaf clover!)
        String[] glyph = GLYPHS.get(rank);
        int gx = rank.equals("10") ? 2 : (rank.equals("queen") ? 2 : 3);
        drawSprite(img, glyph, gx, 3, mainColor, false);
        String[] cornerSuit = suit.equals("clubs") ? SUIT_PIP.get(suit) : SUIT_MINI.get(suit);
        int csw = cornerSuit[0].length();
        int csh = cornerSuit.length;
        int csx = suit.equals("clubs") ? 1 : 2;
        drawSprite(img, cornerSuit, csx, 11, mainColor, false);

        // Bottom-right index & crisp mini suit (180-degree rotated)
        int gw = glyph[0].length();
        int bgx = CARD_W - gx - gw;
        drawSprite(img, glyph, bgx, CARD_H - 3 - glyph.length, mainColor, true);
        drawSprite(img, cornerSuit, CARD_W - csx - csw, CARD_H - 11 - csh, mainColor, true);

        // Center artwork
        switch (rank) {
            case "6", "7", "8", "9", "10" -> drawNumberPips(img, suit, rank, mainColor, darkColor);
            case "jack" -> drawCourtCard(img, suit, "jack", mainColor, darkColor, hiColor);
            case "queen" -> drawCourtCard(img, suit, "queen", mainColor, darkColor, hiColor);
            case "king" -> drawCourtCard(img, suit, "king", mainColor, darkColor, hiColor);
            case "ace" -> drawAceCenter(img, suit, mainColor, darkColor, hiColor);
        }

        return img;
    }

    private static void drawNumberPips(BufferedImage img, String suit, String rank, int mainColor, int darkColor) {
        String[] pip = SUIT_PIP.get(suit);
        int leftX = 11;
        int midX = 17;
        int rightX = 24;

        int[][] coords = switch (rank) {
            case "6" -> new int[][]{
                    {leftX, 12, 0}, {rightX, 12, 0},
                    {leftX, 27, 0}, {rightX, 27, 0},
                    {leftX, 43, 1}, {rightX, 43, 1}
            };
            case "7" -> new int[][]{
                    {leftX, 12, 0}, {rightX, 12, 0},
                    {midX, 20, 0},
                    {leftX, 27, 0}, {rightX, 27, 0},
                    {leftX, 43, 1}, {rightX, 43, 1}
            };
            case "8" -> new int[][]{
                    {leftX, 11, 0}, {rightX, 11, 0},
                    {midX, 19, 0},
                    {leftX, 27, 0}, {rightX, 27, 0},
                    {midX, 36, 1},
                    {leftX, 44, 1}, {rightX, 44, 1}
            };
            case "9" -> new int[][]{
                    {leftX, 9, 0}, {rightX, 9, 0},
                    {leftX, 20, 0}, {rightX, 20, 0},
                    {midX, 27, 0},
                    {leftX, 35, 1}, {rightX, 35, 1},
                    {leftX, 46, 1}, {rightX, 46, 1}
            };
            default -> new int[][]{ // 10
                    {leftX, 8, 0}, {rightX, 8, 0},
                    {midX, 15, 0},
                    {leftX, 20, 0}, {rightX, 20, 0},
                    {leftX, 35, 1}, {rightX, 35, 1},
                    {midX, 40, 1},
                    {leftX, 47, 1}, {rightX, 47, 1}
            };
        };

        for (int[] c : coords) {
            boolean flip = c[2] == 1;
            drawSprite(img, pip, c[0] + 1, c[1] + 1, 0x2A000000, flip);
            drawSpriteShaded(img, pip, c[0], c[1], mainColor, darkColor, flip);
        }
    }

    private static void drawCourtCard(BufferedImage img, String suit, String rank, int mainColor, int darkColor, int hiColor) {
        int fx1 = 10, fy1 = 10, fx2 = CARD_W - 11, fy2 = CARD_H - 11;
        fillRect(img, fx1, fy1, fx2 - fx1 + 1, fy2 - fy1 + 1, 0xFFF2E6C8);
        drawBox(img, fx1, fy1, fx2 - fx1 + 1, fy2 - fy1 + 1, C_FRAME_GOLD_DK);
        drawBox(img, fx1 + 1, fy1 + 1, fx2 - fx1 - 1, fy2 - fy1 - 1, C_FRAME_GOLD);

        int bgCol = (suit.equals("hearts") || suit.equals("diamonds")) ? 0xFFF7E2DA : 0xFFE3E7F0;
        fillRect(img, fx1 + 2, fy1 + 2, fx2 - fx1 - 3, fy2 - fy1 - 3, bgCol);

        for (int y = fy1 + 2; y <= fy2 - 2; y++) {
            for (int x = fx1 + 2; x <= fx2 - 2; x++) {
                if (((x + y) & 3) == 0) {
                    img.setRGB(x, y, 0xFFEADCC2);
                }
            }
        }

        int robeCol = (suit.equals("hearts") || suit.equals("diamonds")) ? C_ROYAL_CRIMSON : C_ROYAL_BLUE;
        fillRect(img, 14, 37, 16, 13, robeCol);
        drawBox(img, 14, 37, 16, 13, C_OUTLINE);
        for (int i = 0; i < 12; i++) {
            setPixelSafe(img, 16 + i, 38 + (i * 10 / 12), C_FRAME_GOLD);
            setPixelSafe(img, 17 + i, 38 + (i * 10 / 12), C_FRAME_GOLD_HI);
        }

        fillRect(img, 17, 25, 10, 11, 0xFFF0C9A0);
        drawBox(img, 17, 25, 10, 11, C_OUTLINE);
        img.setRGB(19, 29, C_BLK);
        img.setRGB(24, 29, C_BLK);

        if (rank.equals("jack")) {
            fillRect(img, 15, 20, 14, 5, robeCol);
            drawBox(img, 15, 20, 14, 5, C_OUTLINE);
            fillRect(img, 16, 23, 12, 2, C_FRAME_GOLD);
            fillRect(img, 26, 15, 3, 6, mainColor);
            img.setRGB(28, 14, hiColor);
            for (int y = 26; y <= 36; y++) {
                img.setRGB(13, y, C_STEEL);
                img.setRGB(14, y, C_STEEL_DK);
            }
            img.setRGB(13, 25, C_PAPER_HI);
            fillRect(img, 12, 34, 4, 2, C_FRAME_GOLD);
        } else if (rank.equals("queen")) {
            fillRect(img, 16, 21, 12, 4, C_FRAME_GOLD);
            drawBox(img, 16, 21, 12, 4, C_FRAME_GOLD_DK);
            img.setRGB(18, 19, C_FRAME_GOLD);
            img.setRGB(21, 18, C_FRAME_GOLD_HI);
            img.setRGB(22, 18, C_FRAME_GOLD_HI);
            img.setRGB(21, 19, C_FRAME_GOLD);
            img.setRGB(22, 19, C_FRAME_GOLD);
            img.setRGB(25, 19, C_FRAME_GOLD);
            img.setRGB(21, 22, mainColor);
            img.setRGB(22, 22, hiColor);
            fillRect(img, 15, 25, 2, 11, 0xFFB87A30);
            fillRect(img, 27, 25, 2, 11, 0xFFB87A30);
            img.setRGB(18, 31, 0xFFE89890);
            img.setRGB(25, 31, 0xFFE89890);
            img.setRGB(21, 33, C_RED_DK);
            img.setRGB(22, 33, C_RED_DK);
        } else {
            fillRect(img, 15, 19, 14, 6, C_FRAME_GOLD);
            drawBox(img, 15, 19, 14, 6, C_FRAME_GOLD_DK);
            fillRect(img, 15, 16, 3, 3, C_FRAME_GOLD);
            fillRect(img, 20, 15, 4, 4, C_FRAME_GOLD_HI);
            fillRect(img, 26, 16, 3, 3, C_FRAME_GOLD);
            img.setRGB(17, 21, mainColor);
            img.setRGB(21, 21, mainColor);
            img.setRGB(22, 21, hiColor);
            img.setRGB(26, 21, mainColor);
            fillRect(img, 18, 32, 8, 4, 0xFF6B4C35);
            fillRect(img, 20, 33, 4, 1, 0xFFF0C9A0);
            for (int y = 26; y <= 38; y++) {
                img.setRGB(30, y, C_FRAME_GOLD);
            }
            fillRect(img, 29, 24, 3, 3, C_FRAME_GOLD_HI);
            img.setRGB(30, 25, mainColor);
        }

        String[] robeSuit = suit.equals("clubs") ? SUIT_PIP.get(suit) : SUIT_MINI.get(suit);
        int rsw = robeSuit[0].length();
        int rsh = robeSuit.length;
        int rx = 22 - rsw / 2;
        int ry = 43 - rsh / 2;
        drawSprite(img, robeSuit, rx, ry + 1, C_PAPER_HI, false);
        drawSprite(img, robeSuit, rx, ry, mainColor, false);
    }

    private static void drawAceCenter(BufferedImage img, String suit, int mainColor, int darkColor, int hiColor) {
        drawBox(img, 10, 12, 24, 40, C_FRAME_GOLD);
        img.setRGB(12, 14, C_FRAME_GOLD_DK);
        img.setRGB(31, 14, C_FRAME_GOLD_DK);
        img.setRGB(12, 49, C_FRAME_GOLD_DK);
        img.setRGB(31, 49, C_FRAME_GOLD_DK);

        String[] big = SUIT_LARGE.get(suit);
        int sx = (CARD_W - 17) / 2;
        int sy = (CARD_H - 17) / 2;
        drawSprite(img, big, sx + 1, sy + 1, 0x40000000, false);
        drawSpriteDetailed(img, big, sx, sy, mainColor, darkColor, hiColor);
    }

    private static BufferedImage generateCardBack() {
        BufferedImage img = createCardBase();

        int x1 = 3, y1 = 3, x2 = CARD_W - 4, y2 = CARD_H - 4;
        fillRect(img, x1, y1, x2 - x1 + 1, y2 - y1 + 1, 0xFF7B1B24);
        drawBox(img, x1, y1, x2 - x1 + 1, y2 - y1 + 1, 0xFF470D13);
        drawBox(img, x1 + 2, y1 + 2, x2 - x1 - 3, y2 - y1 - 3, C_FRAME_GOLD);

        for (int y = y1 + 4; y <= y2 - 4; y++) {
            for (int x = x1 + 4; x <= x2 - 4; x++) {
                int dx = Math.abs((x - 22) % 8);
                int dy = Math.abs((y - 32) % 8);
                if (Math.abs(dx - 4) + Math.abs(dy - 4) == 3) {
                    img.setRGB(x, y, 0xFF9C2935);
                } else if (Math.abs(dx - 4) + Math.abs(dy - 4) == 0) {
                    img.setRGB(x, y, C_FRAME_GOLD_DK);
                }
            }
        }

        int cx = CARD_W / 2;
        int cy = CARD_H / 2;
        for (int dy = -9; dy <= 9; dy++) {
            for (int dx = -9; dx <= 9; dx++) {
                int dist = Math.abs(dx) + Math.abs(dy);
                if (dist == 9) {
                    img.setRGB(cx + dx, cy + dy, C_FRAME_GOLD_HI);
                } else if (dist == 8) {
                    img.setRGB(cx + dx, cy + dy, C_FRAME_GOLD_DK);
                } else if (dist < 8) {
                    int c = (dist <= 3) ? C_FRAME_GOLD : ((dist % 2 == 0) ? 0xFF5A1118 : 0xFF7B1B24);
                    img.setRGB(cx + dx, cy + dy, c);
                }
            }
        }
        img.setRGB(cx, cy, C_PAPER_HI);
        return img;
    }

    private static BufferedImage generateSuitIcon(String suit) {
        BufferedImage img = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
        boolean red = suit.equals("hearts") || suit.equals("diamonds");
        int mainColor = red ? C_RED : C_BLK;
        int darkColor = red ? C_RED_DK : C_BLK_DK;
        int hiColor = red ? C_RED_HI : C_BLK_HI;

        String[] big = SUIT_LARGE.get(suit);
        int ox = 3, oy = 3;

        int halo = red ? 0xFF3B090C : 0xFFE6DEC5;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx != 0 || dy != 0) {
                    drawSprite(img, big, ox + dx, oy + dy, halo, false);
                }
            }
        }
        drawSpriteDetailed(img, big, ox, oy, mainColor, darkColor, hiColor);
        return img;
    }

    /**
     * Generates a shaded white monochrome suit icon with a subtle dark border so multiplying
     * by any deck style's RGB color produces crisp, vibrant suit emblems on tabletop and HUD.
     */
    private static BufferedImage generateTintableSuitIcon(String suit) {
        BufferedImage img = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
        String[] big = SUIT_LARGE.get(suit);
        int ox = 3, oy = 3;

        int border = 0xFF36363A;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx != 0 || dy != 0) {
                    drawSprite(img, big, ox + dx, oy + dy, border, false);
                }
            }
        }
        drawSpriteDetailed(img, big, ox, oy, 0xFFEAEAEA, 0xFFB8B8B8, 0xFFFFFFFF);
        return img;
    }

    private static BufferedImage generateRoundTableTop() {
        int size = 128;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Random rng = new Random(707);
        double center = (size - 1) / 2.0;

        // Rich dark walnut rail tones and refined salon emerald felt tones
        int[] woodRing = {0xFF6B4322, 0xFF5D391B, 0xFF794D28, 0xFF4F2F16};
        int[] feltPalette = {0xFF1C6235, 0xFF1A5C31, 0xFF1E6738, 0xFF18572E};
        int antiqueBrass = 0xFFB89042;
        int antiqueBrassHi = 0xFFD9B462;
        int antiqueBrassDk = 0xFF765720;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                double dx = x - center;
                double dy = y - center;
                double qx = Math.abs(dx) - 47.0;
                double qy = Math.abs(dy) - 47.0;
                double sdf = Math.hypot(Math.max(qx, 0.0), Math.max(qy, 0.0))
                        + Math.min(Math.max(qx, qy), 0.0) - 16.0;
                double d = -sdf; // inward distance in HD pixels from outer rim
                double angle = Math.atan2(dy, dx);
                double r = Math.hypot(dx, dy);

                if (d < 6.5) {
                    // Raised 3D walnut rail (matches 2.5-unit rail width in card_table.json)
                    int grainIdx = (int) (Math.abs(Math.floor(angle * 22.0) + Math.floor(d * 0.9)) + rng.nextInt(2)) % woodRing.length;
                    int col = woodRing[grainIdx];
                    if (((int) (x * 0.45 + y * 0.30) & 7) == 0) {
                        col = darken(col, 0.91f);
                    }
                    if (d < 1.6) {
                        col = darken(col, 0.72f); // Crisp outer rail bevel shadow
                    } else if (d >= 5.2) {
                        col = lighten(col, 1.14f); // Warm inner rail lip highlight
                    }
                    // Corner & cardinal antique-brass rail plates with subtle highlight
                    double deg = Math.toDegrees(angle);
                    double mod45 = Math.abs(((deg % 45.0) + 45.0) % 45.0);
                    double mod90 = Math.abs(((deg % 90.0) + 90.0) % 90.0);
                    boolean isDiagonalCorner = (mod45 < 3.0 || mod45 > 42.0) && !(mod90 < 4.0 || mod90 > 86.0);
                    if (isDiagonalCorner && d >= 1.8 && d <= 4.8) {
                        col = (d < 2.6 || d > 4.2) ? antiqueBrassDk : antiqueBrassHi;
                    } else if (d >= 2.4 && d <= 4.0 && (mod90 < 1.5 || mod90 > 88.5)) {
                        col = antiqueBrass;
                    }
                    img.setRGB(x, y, col);
                } else if (d < 7.8) {
                    // Recessed antique-brass inner trim fillet where the rail meets the felt
                    int col = (d < 7.1) ? antiqueBrassDk : antiqueBrass;
                    if (((x + y) & 3) == 0) {
                        col = antiqueBrassHi;
                    }
                    img.setRGB(x, y, col);
                } else {
                    int base = feltPalette[(x + y * 3 + rng.nextInt(2)) % feltPalette.length];
                    // Smooth warm overhead-lamp vignette: luminous center fading into moody corners
                    double normR = Math.min(1.0, r / 62.0);
                    float lampFactor = 1.13f - (float) (normR * normR) * 0.30f;
                    int col = darken(base, lampFactor);
                    // Fine woven felt micro-texture (low contrast so cards always read cleanly)
                    if (((x ^ y) & 3) == 0) {
                        col = darken(col, 0.97f);
                    }
                    // Soft ambient-occlusion drop shadow cast by the raised 3D wooden rail onto the felt
                    if (d < 12.2) {
                        float ao = 0.74f + 0.26f * (float) ((d - 7.8) / 4.4);
                        col = darken(col, ao);
                    }
                    // Refined double-hairline antique-brass zoning ring separating center playfield from corners
                    double outerRingDist = Math.abs(r - 36.0);
                    double innerRingDist = Math.abs(r - 34.0);
                    if (outerRingDist < 0.55) {
                        col = blendRgb(col, antiqueBrassHi, 0.52f);
                    } else if (innerRingDist < 0.45) {
                        col = blendRgb(col, antiqueBrass, 0.36f);
                    } else if (r > 34.4 && r < 35.5) {
                        col = darken(col, 0.90f); // Subtle inlaid groove between hairlines
                    }
                    // Subtle 8-way compass accent pips on the zoning ring
                    double deg = Math.toDegrees(angle);
                    double mod45 = Math.abs(((deg % 45.0) + 45.0) % 45.0);
                    if (r >= 33.4 && r <= 36.6 && (mod45 < 1.3 || mod45 > 43.7)) {
                        col = blendRgb(col, antiqueBrassHi, 0.48f);
                    }
                    // Understated salon center medallion filigree (never competes with cards)
                    double manhattan = Math.abs(dx) + Math.abs(dy);
                    if (Math.abs(manhattan - 10.0) < 0.75 || Math.abs(manhattan - 6.5) < 0.55) {
                        col = blendRgb(col, antiqueBrass, 0.20f);
                    } else if (manhattan < 2.2) {
                        col = blendRgb(col, antiqueBrassHi, 0.26f);
                    }
                    img.setRGB(x, y, col);
                }
            }
        }
        return img;
    }

    /**
     * Generates the seamless 240x144 (5:3 ratio, 48 px/block, mipmap-safe /16) top surface texture
     * for the 5x3 oval/stadium salon card table: raised walnut rail, antique brass corner & cardinal
     * accents, recessed brass inner fillet, soft rail AO shadow, warm overhead lamp vignette,
     * double-hairline stadium betting ring, and subtle center salon filigree.
     */
    private static BufferedImage generateOvalTableTop() {
        int width = 240;  // 5 blocks * 48 px
        int height = 144; // 3 blocks * 48 px
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Random rng = new Random(709);
        double cx = (width - 1) / 2.0;
        double cy = (height - 1) / 2.0;

        // Corner radius R = 12 model units = 36 px -> straight X in [-84..+84], straight Z in [-36..+36]
        double cornerR = 36.0;
        double halfBoxX = (width / 2.0) - cornerR;   // 84.0 px
        double halfBoxY = (height / 2.0) - cornerR;  // 36.0 px

        // Stadium inner zoning ring: straight segment half-len = 46 px, end radius = 40 px
        // Outer ring spans X in [-86..+86] (+/-1.79 blocks) and Z in [-40..+40] (+/-0.83 blocks)
        double ringHalfLen = 46.0;
        double ringRadius = 40.0;

        int[] woodRing = {0xFF6B4322, 0xFF5D391B, 0xFF794D28, 0xFF4F2F16};
        int[] feltPalette = {0xFF1C6235, 0xFF1A5C31, 0xFF1E6738, 0xFF18572E};
        int antiqueBrass = 0xFFB89042;
        int antiqueBrassHi = 0xFFD9B462;
        int antiqueBrassDk = 0xFF765720;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double dx = x - cx;
                double dy = y - cy;

                double qx = Math.abs(dx) - halfBoxX;
                double qy = Math.abs(dy) - halfBoxY;
                double sdf = Math.hypot(Math.max(qx, 0.0), Math.max(qy, 0.0))
                        + Math.min(Math.max(qx, qy), 0.0) - cornerR;
                double d = -sdf; // inward distance in px from outer rim (7.5 px = 2.5 model units)

                // Stadium SDF for the central antique-brass zoning oval
                double clampedDx = Math.max(-ringHalfLen, Math.min(ringHalfLen, dx));
                double ringDistFromSpine = Math.hypot(dx - clampedDx, dy);

                if (d < 7.5) {
                    // Raised 3D walnut rail (2.5 model units = 7.5 px)
                    double angle = Math.atan2(dy, dx);
                    int grainIdx = (int) (Math.abs(Math.floor((dx * 0.22) + (dy * 0.22)) + Math.floor(d * 0.85))
                            + rng.nextInt(2)) % woodRing.length;
                    int col = woodRing[grainIdx];
                    if (((int) (x * 0.40 + y * 0.28) & 7) == 0) {
                        col = darken(col, 0.91f);
                    }
                    if (d < 1.8) {
                        col = darken(col, 0.72f); // Outer rail bevel shadow
                    } else if (d >= 6.0) {
                        col = lighten(col, 1.14f); // Inner rail lip highlight
                    }

                    // Antique-brass corner inlays at the 4 rounded corners (qx > 0 && qy > 0 near 45 deg)
                    boolean isCornerArc = qx > 0.0 && qy > 0.0;
                    if (isCornerArc && d >= 2.0 && d <= 5.4) {
                        double cAng = Math.toDegrees(Math.atan2(qy, qx));
                        if (Math.abs(cAng - 45.0) < 6.5) {
                            col = (d < 2.9 || d > 4.6) ? antiqueBrassDk : antiqueBrassHi;
                        }
                    } else if (d >= 2.6 && d <= 4.6) {
                        // Subtle brass divider pips at cardinal midpoints (between long-side seats & at end caps)
                        boolean cardinalTopBottom = Math.abs(dx) < 2.2 && Math.abs(dy) > (height * 0.5 - 8.0);
                        boolean cardinalLeftRight = Math.abs(dy) < 2.2 && Math.abs(dx) > (width * 0.5 - 8.0);
                        if (cardinalTopBottom || cardinalLeftRight) {
                            col = antiqueBrass;
                        }
                    }
                    img.setRGB(x, y, col);
                } else if (d < 9.2) {
                    // Recessed antique-brass inner trim fillet where the wooden rail meets the felt
                    int col = (d < 8.3) ? antiqueBrassDk : antiqueBrass;
                    if (((x + y) & 3) == 0) {
                        col = antiqueBrassHi;
                    }
                    img.setRGB(x, y, col);
                } else {
                    int base = feltPalette[(x + y * 3 + rng.nextInt(2)) % feltPalette.length];
                    // Smooth elliptical overhead-lamp vignette
                    double ex = dx / (width * 0.5);
                    double ey = dy / (height * 0.5);
                    double normR = Math.min(1.0, Math.hypot(ex, ey));
                    float lampFactor = 1.13f - (float) (normR * normR) * 0.29f;
                    int col = darken(base, lampFactor);

                    // Fine woven felt micro-texture
                    if (((x ^ y) & 3) == 0) {
                        col = darken(col, 0.97f);
                    }
                    // Soft ambient-occlusion shadow cast by the raised 3D wooden rail onto the felt
                    if (d < 14.4) {
                        float ao = 0.74f + 0.26f * (float) ((d - 9.2) / 5.2);
                        col = darken(col, ao);
                    }

                    // Double-hairline antique-brass stadium zoning ring framing the playfield
                    double outerRingDist = Math.abs(ringDistFromSpine - (ringRadius + 1.2));
                    double innerRingDist = Math.abs(ringDistFromSpine - (ringRadius - 1.0));
                    if (outerRingDist < 0.65) {
                        col = blendRgb(col, antiqueBrassHi, 0.54f);
                    } else if (innerRingDist < 0.55) {
                        col = blendRgb(col, antiqueBrass, 0.38f);
                    } else if (ringDistFromSpine > ringRadius - 0.5 && ringDistFromSpine < ringRadius + 0.7) {
                        col = darken(col, 0.90f); // Subtle inlaid groove between hairlines
                    }

                    // Subtle accent pips on the stadium ring (top/bottom center, left/right end caps, 4 diagonal shoulder points)
                    if (ringDistFromSpine >= ringRadius - 1.6 && ringDistFromSpine <= ringRadius + 1.8) {
                        boolean topBottomPip = Math.abs(dx) < 1.5;
                        boolean leftRightPip = Math.abs(dy) < 1.5 && Math.abs(dx) > ringHalfLen;
                        boolean shoulderPip = Math.abs(Math.abs(dx) - ringHalfLen) < 1.4;
                        if (topBottomPip || leftRightPip || shoulderPip) {
                            col = blendRgb(col, antiqueBrassHi, 0.45f);
                        }
                    }

                    // Subtle seat-bay divider hairlines on the outer felt ring between the two long-side seats
                    if (Math.abs(dx) < 0.75 && ringDistFromSpine > ringRadius + 4.0 && d > 12.5) {
                        col = blendRgb(col, antiqueBrass, 0.14f);
                    }

                    // Understated salon center medallion filigree
                    double manhattan = Math.abs(dx) + Math.abs(dy);
                    if (Math.abs(manhattan - 13.0) < 0.85 || Math.abs(manhattan - 8.5) < 0.65) {
                        col = blendRgb(col, antiqueBrass, 0.20f);
                    } else if (manhattan < 2.6) {
                        col = blendRgb(col, antiqueBrassHi, 0.26f);
                    }

                    img.setRGB(x, y, col);
                }
            }
        }
        return img;
    }

    private static int blendRgb(int dst, int src, float alpha) {
        int r = Math.round(((src >> 16) & 0xFF) * alpha + ((dst >> 16) & 0xFF) * (1 - alpha));
        int g = Math.round(((src >> 8) & 0xFF) * alpha + ((dst >> 8) & 0xFF) * (1 - alpha));
        int b = Math.round((src & 0xFF) * alpha + (dst & 0xFF) * (1 - alpha));
        return (0xFF << 24) | (r << 16) | (g << 8) | b;
    }

    private static BufferedImage generateTableTop() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Random rng = new Random(101);
        int[] oakPalette = {0xFF9C7644, 0xFF8C6638, 0xFFA8824D, 0xFF7A562C};
        int[] feltPalette = {0xFF1F6A38, 0xFF1C6032, 0xFF24753F, 0xFF1A572D};

        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                if (x < 2 || x > 13 || y < 2 || y > 13) {
                    boolean outerRim = (x == 0 || y == 0 || x == 15 || y == 15);
                    int base = oakPalette[(x + y * 3 + rng.nextInt(2)) % oakPalette.length];
                    if (outerRim) {
                        base = darken(base, 0.84f);
                    }
                    if ((x == 1 || x == 14) && (y == 1 || y == 14)) {
                        base = 0xFF5C3E1E;
                    }
                    img.setRGB(x, y, base);
                } else if (x == 2 || x == 13 || y == 2 || y == 13) {
                    img.setRGB(x, y, ((x + y) % 2 == 0) ? 0xFF5A3C1E : 0xFF7A5A2B);
                } else {
                    int felt = feltPalette[rng.nextInt(feltPalette.length)];
                    if (x == 3 || y == 3) {
                        felt = darken(felt, 0.88f);
                    }
                    img.setRGB(x, y, felt);
                }
            }
        }
        return img;
    }

    private static BufferedImage generateTableSide() {
        int s = 32;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Random rng = new Random(202);
        int[] oak = {0xFF9E7845, 0xFF8D6839, 0xFFAA844E, 0xFF7B582E};

        for (int y = 0; y < s; y++) {
            boolean seam = (y == 0 || y == 1 || y == 7 || y == 16 || y == 24 || y == 31);
            for (int x = 0; x < s; x++) {
                int c = oak[(x / 5 + y / 2 + rng.nextInt(2)) % oak.length];
                if (seam) {
                    c = darken(c, 0.72f);
                } else if (y == 2 || y == 3) {
                    c = (x % 6 == 0) ? 0xFF1A5E31 : 0xFF226E3B;
                } else if (y == 17) {
                    c = lighten(c, 1.08f);
                }
                img.setRGB(x, y, c);
            }
        }
        return img;
    }

    private static BufferedImage generateTableLeg() {
        int s = 32;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Random rng = new Random(303);
        int[] oak = {0xFF855F32, 0xFF765229, 0xFF946D3D, 0xFF664420};

        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                int c = oak[(y / 5 + x / 2 + rng.nextInt(2)) % oak.length];
                if (x == 0 || x == 31 || y == 0 || y == 31) {
                    c = darken(c, 0.76f);
                } else if (x == 1 || y == 1) {
                    c = darken(c, 0.86f);
                } else if (x == 2 && (y & 3) == 0) {
                    c = lighten(c, 1.09f);
                }
                img.setRGB(x, y, c);
            }
        }
        return img;
    }

    private static BufferedImage generateChairWood() {
        int s = 32;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Random rng = new Random(404);
        int[] oak = {0xFF8C6236, 0xFF7D562E, 0xFF9B6F40, 0xFF6E4A25};

        for (int y = 0; y < s; y++) {
            boolean plankSeam = (y % 8 == 0);
            for (int x = 0; x < s; x++) {
                int c = oak[(x / 4 + y / 2 + rng.nextInt(2)) % oak.length];
                if (plankSeam) {
                    c = darken(c, 0.75f);
                } else if (y % 8 == 1 || y % 8 == 2) {
                    c = lighten(c, 1.06f);
                } else if (((x + y * 2) & 7) == 0) {
                    c = darken(c, 0.93f);
                }
                img.setRGB(x, y, c);
            }
        }
        return img;
    }

    private static BufferedImage generateChairCushion() {
        int s = 32;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Random rng = new Random(505);
        int[] velvet = {0xFF7E1F28, 0xFF701A22, 0xFF8C2530, 0xFF66161D};

        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                int c = velvet[(x + y * 3 + rng.nextInt(2)) % velvet.length];
                if (x <= 1 || y <= 1 || x >= s - 2 || y >= s - 2) {
                    c = darken(c, 0.72f); // Plush piping shadow
                } else if (x == 2 || y == 2 || x == s - 3 || y == s - 3) {
                    c = blendRgb(c, C_FRAME_GOLD, 0.38f); // Subtle gold trim piping
                } else if ((Math.abs(x - 10) <= 1 || Math.abs(x - 21) <= 1)
                        && (Math.abs(y - 10) <= 1 || Math.abs(y - 21) <= 1)) {
                    c = 0xFF470C12; // Tufted button dimple
                } else if ((x == 8 || x == 19) && (y == 8 || y == 19)) {
                    c = lighten(c, 1.16f); // Cushion tuft highlight
                } else if (((x + y) & 3) == 0) {
                    c = darken(c, 0.94f);
                }
                img.setRGB(x, y, c);
            }
        }
        return img;
    }

    private static BufferedImage generateGarlandGlow() {
        int s = 32;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        double c = (s - 1) / 2.0;
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                double dist = Math.hypot(x - c, y - c) / c;
                double a = Math.max(0.0, 1.0 - dist);
                a = a * a;
                int alphaByte = (int) Math.round(a * 255.0);
                img.setRGB(x, y, (alphaByte << 24) | 0x00FFFFFF);
            }
        }
        return img;
    }

    private static void generateRadioTextures() throws IOException {
        savePng(generateRadioFront(), BASE_TEX_DIR + "/block/radio_front.png");
        savePng(generateRadioSide(), BASE_TEX_DIR + "/block/radio_side.png");
        savePng(generateRadioTop(), BASE_TEX_DIR + "/block/radio_top.png");
        savePng(generateRadioBack(), BASE_TEX_DIR + "/block/radio_back.png");
    }

    private static BufferedImage createRadioWalnutBase(long seed, float darkness) {
        int s = 32;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Random rng = new Random(seed);
        int[] walnut = {0xFF5D3A20, 0xFF503019, 0xFF6A4326, 0xFF452814};

        for (int y = 0; y < s; y++) {
            int rowShift = rng.nextInt(walnut.length);
            for (int x = 0; x < s; x++) {
                int c = walnut[(x / 6 + y / 2 + rowShift + rng.nextInt(2)) % walnut.length];
                if (((y * 3 + x / 4) % 7) == 0) {
                    c = darken(c, 0.90f);
                }
                if (darkness != 1.0f) {
                    c = darken(c, darkness);
                }
                // Beveled outer walnut frame
                if (x == 0 || y == 0 || x == s - 1 || y == s - 1) {
                    c = darken(c, 0.58f);
                } else if (x == 1 || y == 1) {
                    c = lighten(c, 1.22f);
                } else if (x == s - 2 || y == s - 2) {
                    c = darken(c, 0.74f);
                }
                img.setRGB(x, y, c);
            }
        }
        return img;
    }

    private static BufferedImage generateRadioFront() {
        BufferedImage img = createRadioWalnutBase(901L, 1.0f);

        // Subtle inner walnut trim
        drawBox(img, 2, 2, 28, 28, 0xFF3A2110);

        // Brass corner pins
        img.setRGB(2, 2, C_FRAME_GOLD_HI);
        img.setRGB(29, 2, C_FRAME_GOLD_HI);
        img.setRGB(2, 29, C_FRAME_GOLD);
        img.setRGB(29, 29, C_FRAME_GOLD);

        // Left half: woven brass/dark-gold speaker grille (x=3..15, y=4..27)
        drawBox(img, 3, 4, 13, 24, C_FRAME_GOLD_DK);
        fillRect(img, 4, 5, 11, 22, 0xFF21160E);
        for (int y = 5; y <= 26; y++) {
            for (int x = 4; x <= 14; x++) {
                boolean weaveA = ((x + y) & 1) == 0;
                boolean rib = (y % 4 == 1);
                if (weaveA && rib) {
                    img.setRGB(x, y, C_FRAME_GOLD_HI);
                } else if (weaveA) {
                    img.setRGB(x, y, 0xFF9C7628);
                } else if (rib) {
                    img.setRGB(x, y, 0xFF6B4E1B);
                } else {
                    img.setRGB(x, y, 0xFF2A1C12);
                }
            }
        }
        // Subtle brass highlight along top-left of grille bezel
        for (int x = 3; x <= 15; x++) {
            img.setRGB(x, 4, C_FRAME_GOLD);
        }

        // Upper-right: glowing amber backlit frequency dial (x=17..28, y=5..14)
        drawBox(img, 17, 5, 12, 10, 0xFF2B190D);
        drawBox(img, 18, 6, 10, 8, C_FRAME_GOLD_DK);
        for (int y = 7; y <= 12; y++) {
            for (int x = 19; x <= 26; x++) {
                float glow = 1.0f - Math.abs(y - 9.5f) * 0.08f;
                int amber = (y <= 8) ? 0xFFF7CA68 : 0xFFE8A438;
                img.setRGB(x, y, darken(amber, glow));
            }
        }
        // Dark horizontal scale bar & ticks
        for (int x = 19; x <= 26; x++) {
            img.setRGB(x, 10, 0xFF4A2C12);
            if ((x & 1) == 1) {
                img.setRGB(x, 9, 0xFF3A200B);
            }
        }
        // Crisp red tuning indicator needle
        for (int y = 7; y <= 12; y++) {
            img.setRGB(24, y, 0xFFD92428);
        }
        img.setRGB(24, 7, 0xFFFF5E62);

        // Lower-right: dark recessed control plate with two brass rotary knobs (x=17..28, y=17..27)
        fillRect(img, 17, 17, 12, 11, 0xFF2A190E);
        drawBox(img, 17, 17, 12, 11, 0xFF472A16);
        drawRadioKnob(img, 20, 22);
        drawRadioKnob(img, 25, 22);

        return img;
    }

    private static void drawRadioKnob(BufferedImage img, int cx, int cy) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int d2 = dx * dx + dy * dy;
                if (d2 > 5) {
                    continue;
                }
                int col;
                if (d2 >= 4) {
                    col = 0xFF1A1008;
                } else if (dx <= 0 && dy <= 0) {
                    col = C_FRAME_GOLD_HI;
                } else if (dx >= 1 && dy >= 1) {
                    col = C_FRAME_GOLD_DK;
                } else {
                    col = C_FRAME_GOLD;
                }
                setPixelSafe(img, cx + dx, cy + dy, col);
            }
        }
        // Indicator notch
        setPixelSafe(img, cx, cy - 1, 0xFF2B180A);
    }

    private static BufferedImage generateRadioSide() {
        BufferedImage img = createRadioWalnutBase(902L, 0.96f);
        drawBox(img, 2, 2, 28, 28, 0xFF361F10);
        drawBox(img, 3, 3, 26, 26, 0xFF4A2B16);

        // Brass corner accents
        fillRect(img, 2, 2, 3, 3, C_FRAME_GOLD);
        img.setRGB(2, 2, C_FRAME_GOLD_HI);
        fillRect(img, 27, 2, 3, 3, C_FRAME_GOLD);
        img.setRGB(29, 2, C_FRAME_GOLD_DK);
        fillRect(img, 2, 27, 3, 3, C_FRAME_GOLD);
        img.setRGB(2, 29, C_FRAME_GOLD_DK);
        fillRect(img, 27, 27, 3, 3, C_FRAME_GOLD_DK);
        img.setRGB(27, 27, C_FRAME_GOLD);

        return img;
    }

    private static BufferedImage generateRadioTop() {
        BufferedImage img = createRadioWalnutBase(903L, 1.02f);
        // Recessed walnut border
        drawBox(img, 2, 2, 28, 28, 0xFF3A2110);
        drawBox(img, 3, 3, 26, 26, 0xFF70492B);

        // Subtle brushed brass center strip
        for (int y = 13; y <= 18; y++) {
            for (int x = 4; x <= 27; x++) {
                int col;
                if (y == 13 || y == 18 || x == 4 || x == 27) {
                    col = C_FRAME_GOLD_DK;
                } else if (y == 14) {
                    col = ((x & 3) == 0) ? C_FRAME_GOLD : C_FRAME_GOLD_HI;
                } else if (y == 17) {
                    col = darken(C_FRAME_GOLD, 0.86f);
                } else {
                    col = ((x + y) % 5 == 0) ? C_FRAME_GOLD_HI : C_FRAME_GOLD;
                }
                img.setRGB(x, y, col);
            }
        }
        return img;
    }

    private static BufferedImage generateRadioBack() {
        BufferedImage img = createRadioWalnutBase(904L, 0.78f);
        drawBox(img, 2, 2, 28, 28, 0xFF26150A);

        // Brass screw heads in corners
        img.setRGB(4, 4, C_FRAME_GOLD);
        img.setRGB(27, 4, C_FRAME_GOLD);
        img.setRGB(4, 27, C_FRAME_GOLD);
        img.setRGB(27, 27, C_FRAME_GOLD);

        // Horizontal ventilation slots
        for (int slot = 0; slot < 5; slot++) {
            int sy = 7 + slot * 4;
            fillRect(img, 6, sy, 20, 2, 0xFF140B06);
            for (int x = 6; x < 26; x++) {
                img.setRGB(x, sy + 2, 0xFF4F301A);
            }
        }
        return img;
    }

    private static BufferedImage generateEpoletIcon(int level) {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);

        // Classic upright/tapered military shoulder-board silhouette (10px wide, 14px tall centered)
        int x1 = 3, x2 = 12, y1 = 1, y2 = 14;
        int cloth;
        int border;
        int stripe;
        if (level <= 3) {
            cloth = 0xFF4F5D37; // Olive drab
            border = 0xFF2B331C;
            stripe = 0xFFD9B24C;
        } else if (level <= 4) {
            cloth = 0xFF3E5238; // Forest officer
            border = 0xFF9C7624;
            stripe = 0xFFF2D06B;
        } else if (level <= 7) {
            cloth = 0xFF243B5C; // Navy dress board
            border = 0xFFC89B38;
            stripe = 0xFFA6212C; // Crimson lumen
        } else if (level == 8) {
            cloth = 0xFFD1A43B; // Gold brocade General
            border = 0xFF8C1E26;
            stripe = 0xFF8C1E26;
        } else {
            cloth = 0xFF8F1B26; // Royal crimson Generalissimo
            border = 0xFFF5D46B;
            stripe = 0xFFF5D46B;
        }

        // Subtle shadow + silhouette
        for (int y = y1; y <= y2; y++) {
            int rowX1 = (y == y1) ? x1 + 2 : ((y == y1 + 1) ? x1 + 1 : x1);
            int rowX2 = (y == y1) ? x2 - 2 : ((y == y1 + 1) ? x2 - 1 : x2);
            for (int x = rowX1; x <= rowX2; x++) {
                boolean isEdge = (y == y1 || y == y2 || x == rowX1 || x == rowX2);
                int col = isEdge ? border : cloth;
                // Woven texture shimmer
                if (!isEdge && ((x + y) & 1) == 0) {
                    col = level >= 8 ? lighten(col, 1.07f) : darken(col, 0.94f);
                }
                img.setRGB(x, y, col);
            }
        }

        // Dark outer outline for readability on dark/light GUI backgrounds
        int[] outlineMask = new int[16 * 16];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                if ((img.getRGB(x, y) >>> 24) == 0) {
                    boolean nearOpaque = false;
                    if (x > 0 && (img.getRGB(x - 1, y) >>> 24) > 0) nearOpaque = true;
                    if (x < 15 && (img.getRGB(x + 1, y) >>> 24) > 0) nearOpaque = true;
                    if (y > 0 && (img.getRGB(x, y - 1) >>> 24) > 0) nearOpaque = true;
                    if (y < 15 && (img.getRGB(x, y + 1) >>> 24) > 0) nearOpaque = true;
                    if (nearOpaque) {
                        outlineMask[y * 16 + x] = 1;
                    }
                }
            }
        }
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                if (outlineMask[y * 16 + x] == 1) {
                    img.setRGB(x, y, 0xFF1A1410);
                }
            }
        }

        // Top brass button
        img.setRGB(7, 3, C_FRAME_GOLD_HI);
        img.setRGB(8, 3, C_FRAME_GOLD);

        // Rank-specific insignia
        switch (level) {
            case 1 -> {
                // Private (6): clean olive board with small bronze bottom piping
                fillRect(img, 4, 12, 8, 1, 0xFF6B7B4A);
            }
            case 2 -> {
                // Corporal (7): 1 crisp gold stripe
                fillRect(img, 4, 8, 8, 2, stripe);
                fillRect(img, 4, 8, 8, 1, C_FRAME_GOLD_HI);
            }
            case 3 -> {
                // Sergeant (8): 2 crisp gold stripes
                fillRect(img, 4, 6, 8, 2, stripe);
                fillRect(img, 4, 6, 8, 1, C_FRAME_GOLD_HI);
                fillRect(img, 4, 10, 8, 2, stripe);
                fillRect(img, 4, 10, 8, 1, C_FRAME_GOLD_HI);
            }
            case 4 -> {
                // Warrant Officer (9): 2 gold vertical diamond pips
                drawMiniStar(img, 7, 7, C_FRAME_GOLD_HI, C_FRAME_GOLD_DK);
                drawMiniStar(img, 7, 11, C_FRAME_GOLD_HI, C_FRAME_GOLD_DK);
            }
            case 5 -> {
                // Lieutenant (10): 1 crimson stripe + 2 gold stars
                fillRect(img, 7, 5, 2, 9, stripe);
                drawMiniStar(img, 5, 10, C_FRAME_GOLD_HI, C_FRAME_GOLD_DK);
                drawMiniStar(img, 10, 10, C_FRAME_GOLD_HI, C_FRAME_GOLD_DK);
            }
            case 6 -> {
                // Captain (В): 1 crimson stripe + 4 gold stars
                fillRect(img, 7, 5, 2, 9, stripe);
                drawMiniStar(img, 5, 7, C_FRAME_GOLD_HI, C_FRAME_GOLD_DK);
                drawMiniStar(img, 10, 7, C_FRAME_GOLD_HI, C_FRAME_GOLD_DK);
                drawMiniStar(img, 5, 11, C_FRAME_GOLD_HI, C_FRAME_GOLD_DK);
                drawMiniStar(img, 10, 11, C_FRAME_GOLD_HI, C_FRAME_GOLD_DK);
            }
            case 7 -> {
                // Major (Д): 2 crimson stripes + 1 large bright star
                fillRect(img, 5, 5, 1, 9, stripe);
                fillRect(img, 10, 5, 1, 9, stripe);
                drawLargeStar(img, 7, 8, 0xFFFFF4C2, C_FRAME_GOLD);
            }
            case 8 -> {
                // General (К): gold brocade + crimson inner trim + 2 large crimson-gold stars
                drawBox(img, 4, 2, 8, 12, C_FRAME_GOLD_HI);
                drawLargeStar(img, 7, 6, C_RED_HI, C_RED_DK);
                drawLargeStar(img, 7, 11, C_RED_HI, C_RED_DK);
            }
            case 9 -> {
                // Generalissimo (Т): royal crimson + heavy gold brocade frame + grand star + crown crest
                drawBox(img, 4, 2, 8, 12, C_FRAME_GOLD_HI);
                fillRect(img, 6, 4, 4, 1, C_FRAME_GOLD_HI);
                img.setRGB(5, 3, C_FRAME_GOLD_HI);
                img.setRGB(10, 3, C_FRAME_GOLD_HI);
                drawLargeStar(img, 7, 9, 0xFFFFF8D6, C_FRAME_GOLD);
                img.setRGB(7, 9, C_RED_HI);
                img.setRGB(8, 9, C_RED_HI);
            }
            default -> {
            }
        }
        return img;
    }

    private static void drawMiniStar(BufferedImage img, int cx, int cy, int bright, int shadow) {
        setPixelSafe(img, cx, cy, bright);
        setPixelSafe(img, cx, cy - 1, bright);
        setPixelSafe(img, cx - 1, cy, bright);
        setPixelSafe(img, cx + 1, cy, shadow);
        setPixelSafe(img, cx, cy + 1, shadow);
    }

    private static void drawLargeStar(BufferedImage img, int cx, int cy, int bright, int rim) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -1; dx <= 2; dx++) {
                int dist = Math.abs(dx) + Math.abs(dy);
                if (dx >= 0 && dx <= 1 && Math.abs(dy) <= 1) {
                    setPixelSafe(img, cx + dx, cy + dy, bright);
                } else if ((dy == 0 && (dx == -1 || dx == 2)) || (dy == -2 && (dx == 0 || dx == 1)) || (dy == 2 && (dx == 0 || dx == 1))) {
                    setPixelSafe(img, cx + dx, cy + dy, rim);
                } else if (dist == 2 && Math.abs(dy) == 1) {
                    setPixelSafe(img, cx + dx, cy + dy, rim);
                }
            }
        }
    }

    // ---- Drawing Helpers ----

    private static void drawSprite(BufferedImage img, String[] rows, int ox, int oy, int color, boolean rotate180) {
        int h = rows.length;
        int w = rows[0].length();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (rows[y].charAt(x) == '#') {
                    int px = rotate180 ? (ox + (w - 1 - x)) : (ox + x);
                    int py = rotate180 ? (oy + (h - 1 - y)) : (oy + y);
                    blendPixel(img, px, py, color);
                }
            }
        }
    }

    private static void drawSpriteShaded(BufferedImage img, String[] rows, int ox, int oy, int mainColor, int darkColor, boolean rotate180) {
        int h = rows.length;
        int w = rows[0].length();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (rows[y].charAt(x) == '#') {
                    int px = rotate180 ? (ox + (w - 1 - x)) : (ox + x);
                    int py = rotate180 ? (oy + (h - 1 - y)) : (oy + y);
                    boolean bottomEdge = (y == h - 1 || rows[y + 1].charAt(x) != '#');
                    setPixelSafe(img, px, py, bottomEdge ? darkColor : mainColor);
                }
            }
        }
    }

    private static void drawSpriteDetailed(BufferedImage img, String[] rows, int ox, int oy, int mainColor, int darkColor, int hiColor) {
        int h = rows.length;
        int w = rows[0].length();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (rows[y].charAt(x) == '#') {
                    boolean topEdge = (y == 0 || rows[y - 1].charAt(x) != '#');
                    boolean bottomEdge = (y == h - 1 || rows[y + 1].charAt(x) != '#');
                    boolean rightEdge = (x == w - 1 || rows[y].charAt(x + 1) != '#');
                    int col = mainColor;
                    if (bottomEdge || rightEdge) {
                        col = darkColor;
                    } else if (topEdge || (x > 3 && x < 7 && y > 3 && y < 7)) {
                        col = hiColor;
                    }
                    setPixelSafe(img, ox + x, oy + y, col);
                }
            }
        }
    }

    private static void fillRect(BufferedImage img, int x, int y, int w, int h, int color) {
        for (int py = y; py < y + h; py++) {
            for (int px = x; px < x + w; px++) {
                setPixelSafe(img, px, py, color);
            }
        }
    }

    private static void drawBox(BufferedImage img, int x, int y, int w, int h, int color) {
        for (int px = x; px < x + w; px++) {
            setPixelSafe(img, px, y, color);
            setPixelSafe(img, px, y + h - 1, color);
        }
        for (int py = y; py < y + h; py++) {
            setPixelSafe(img, x, py, color);
            setPixelSafe(img, x + w - 1, py, color);
        }
    }

    private static void setPixelSafe(BufferedImage img, int x, int y, int color) {
        if (x >= 0 && y >= 0 && x < img.getWidth() && y < img.getHeight()) {
            img.setRGB(x, y, color);
        }
    }

    private static void blendPixel(BufferedImage img, int x, int y, int argb) {
        if (x < 0 || y < 0 || x >= img.getWidth() || y >= img.getHeight()) {
            return;
        }
        int alpha = (argb >>> 24) & 0xFF;
        if (alpha == 255) {
            img.setRGB(x, y, argb);
            return;
        }
        if (alpha == 0) {
            return;
        }
        int dst = img.getRGB(x, y);
        float a = alpha / 255.0f;
        int r = Math.round(((argb >> 16) & 0xFF) * a + ((dst >> 16) & 0xFF) * (1 - a));
        int g = Math.round(((argb >> 8) & 0xFF) * a + ((dst >> 8) & 0xFF) * (1 - a));
        int b = Math.round((argb & 0xFF) * a + (dst & 0xFF) * (1 - a));
        img.setRGB(x, y, (0xFF << 24) | (r << 16) | (g << 8) | b);
    }

    private static int darken(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.max(0, Math.min(255, Math.round(((argb >> 16) & 0xFF) * factor)));
        int g = Math.max(0, Math.min(255, Math.round(((argb >> 8) & 0xFF) * factor)));
        int b = Math.max(0, Math.min(255, Math.round((argb & 0xFF) * factor)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int lighten(int argb, float factor) {
        return darken(argb, factor);
    }

    private static void savePng(BufferedImage img, String path) throws IOException {
        File out = new File(path);
        File parent = out.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create directory: " + parent);
        }
        ImageIO.write(img, "PNG", out);
    }

    private static void generateAllChipTextures() throws IOException {
        // Matches ChipDenomination: 1 (white), 5 (red), 25 (green), 100 (navy/black), 500 (gold)
        savePng(generateChipTexture("1",   0xFFF2EFE8, 0xFF2B4C7E, 0xFFBDB5A6, 0xFFFFFFFF, 0xFF1F2A3A),
                BASE_TEX_DIR + "/gui/chips/chip_1.png");
        savePng(generateChipTexture("5",   0xFFC9282E, 0xFFF5F0E1, 0xFF8C141A, 0xFFEB5258, 0xFF8A1318),
                BASE_TEX_DIR + "/gui/chips/chip_5.png");
        savePng(generateChipTexture("25",  0xFF1F7A42, 0xFFF5F0E1, 0xFF124D29, 0xFF3DA664, 0xFF124D29),
                BASE_TEX_DIR + "/gui/chips/chip_25.png");
        savePng(generateChipTexture("100", 0xFF1F2B44, 0xFFE8C15A, 0xFF101726, 0xFF475B82, 0xFF151E30),
                BASE_TEX_DIR + "/gui/chips/chip_100.png");
        savePng(generateChipTexture("500", 0xFFD9A32A, 0xFF7B1E3A, 0xFF966914, 0xFFF7E29C, 0xFF6B1830),
                BASE_TEX_DIR + "/gui/chips/chip_500.png");
    }

    private static BufferedImage generateChipTexture(String label,
                                                     int primary,
                                                     int stripe,
                                                     int dark,
                                                     int highlight,
                                                     int textColor) {
        int size = 32;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        double cx = (size - 1) * 0.5;
        double cy = (size - 1) * 0.5;
        int centerCream = 0xFFF7F1E1;
        int centerCreamSh = 0xFFE3D8BE;
        int outline = 0xFF1A1614;

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                double dx = x - cx;
                double dy = y - cy;
                double dist = Math.hypot(dx, dy);
                if (dist > 15.2) {
                    img.setRGB(x, y, C_TRANSPARENT);
                    continue;
                }
                if (dist > 14.1) {
                    img.setRGB(x, y, outline);
                    continue;
                }

                double angle = Math.atan2(dy, dx);
                if (angle < 0) {
                    angle += Math.PI * 2.0;
                }

                int col;
                if (dist > 10.2) {
                    // Outer clay rim with 8 contrasting edge spots
                    double sector = (angle / (Math.PI * 2.0)) * 8.0;
                    double frac = sector - Math.floor(sector);
                    boolean isStripe = frac < 0.34;
                    col = isStripe ? stripe : primary;
                    // Subtle top-left bevel highlight and bottom-right shade
                    if (dx + dy < -9.5) {
                        col = isStripe ? lighten(col, 1.08f) : highlight;
                    } else if (dx + dy > 9.5) {
                        col = isStripe ? darken(col, 0.84f) : dark;
                    }
                } else if (dist > 9.0) {
                    // Recessed decorative ring around inner medallion
                    double dash = (angle / (Math.PI * 2.0)) * 16.0;
                    boolean brightDash = (dash - Math.floor(dash)) < 0.5;
                    col = brightDash ? dark : stripe;
                } else {
                    // Inner ivory medallion
                    col = (dx + dy > 4.5) ? centerCreamSh : centerCream;
                }
                img.setRGB(x, y, col);
            }
        }

        // Draw crisp 3x5 digits centered inside the medallion
        Map<Character, String[]> miniDigits = Map.of(
                '0', new String[]{"###", "#.#", "#.#", "#.#", "###"},
                '1', new String[]{".#.", "##.", ".#.", ".#.", "###"},
                '2', new String[]{"###", "..#", "###", "#..", "###"},
                '5', new String[]{"###", "#..", "###", "..#", "###"}
        );
        int digitW = 3;
        int digitH = 5;
        int gap = 1;
        int totalW = label.length() * digitW + (label.length() - 1) * gap;
        int startX = (size - totalW) / 2;
        int startY = (size - digitH) / 2;

        for (int i = 0; i < label.length(); i++) {
            String[] glyph = miniDigits.get(label.charAt(i));
            if (glyph == null) continue;
            int ox = startX + i * (digitW + gap);
            for (int gy = 0; gy < digitH; gy++) {
                for (int gx = 0; gx < digitW; gx++) {
                    if (glyph[gy].charAt(gx) == '#') {
                        setPixelSafe(img, ox + gx, startY + gy, textColor);
                    }
                }
            }
        }

        return img;
    }

    private static void generateAllGameIcons64() throws IOException {
        savePng(generateDurakIcon64(), BASE_TEX_DIR + "/gui/games/durak.png");
        savePng(generateQosIcon64(), BASE_TEX_DIR + "/gui/games/queen_of_spades.png");
        savePng(generateDevyatkaIcon64(), BASE_TEX_DIR + "/gui/games/devyatka.png");
        savePng(generateChestIcon64(), BASE_TEX_DIR + "/gui/games/chest.png");
        savePng(generateKozelIcon64(), BASE_TEX_DIR + "/gui/games/kozel.png");
        savePng(generatePokerIcon64(), BASE_TEX_DIR + "/gui/games/poker.png");
    }

    private static BufferedImage newIconCanvas64(int haloColor) {
        BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        double cx = 31.5, cy = 31.5;
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                double d = Math.hypot(x - cx, y - cy);
                if (d < 27.0) {
                    int a = (int) Math.round(72 * (1.0 - d / 27.0));
                    img.setRGB(x, y, (a << 24) | (haloColor & 0x00FFFFFF));
                }
            }
        }
        return img;
    }

    private static void drawMiniCard64(BufferedImage img, int x, int y, int w, int h, int borderCol, int fillCol) {
        // Drop shadow
        fillRect(img, x + 2, y + 2, w, h, 0x66000000);
        // Card body
        fillRect(img, x + 1, y + 1, w - 2, h - 2, fillCol);
        // Crisp 1px dark outline + inner gold/cream trim
        drawBox(img, x, y, w, h, C_OUTLINE);
        drawBox(img, x + 1, y + 1, w - 2, h - 2, borderCol);
        // Corner pixel rounding
        setPixelSafe(img, x, y, C_TRANSPARENT);
        setPixelSafe(img, x + w - 1, y, C_TRANSPARENT);
        setPixelSafe(img, x, y + h - 1, C_TRANSPARENT);
        setPixelSafe(img, x + w - 1, y + h - 1, C_TRANSPARENT);
    }

    private static void drawIconGlyph(BufferedImage img, String[] rows, int ox, int oy, int color) {
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < rows[r].length(); c++) {
                if (rows[r].charAt(c) == '#') {
                    setPixelSafe(img, ox + c, oy + r, color);
                }
            }
        }
    }

    private static void drawSparkle64(BufferedImage img, int cx, int cy, int color) {
        setPixelSafe(img, cx, cy, 0xFFFFFFFF);
        setPixelSafe(img, cx - 1, cy, color);
        setPixelSafe(img, cx + 1, cy, color);
        setPixelSafe(img, cx, cy - 1, color);
        setPixelSafe(img, cx, cy + 1, color);
        setPixelSafe(img, cx - 2, cy, darken(color, 0.7f));
        setPixelSafe(img, cx + 2, cy, darken(color, 0.7f));
        setPixelSafe(img, cx, cy - 2, darken(color, 0.7f));
        setPixelSafe(img, cx, cy + 2, darken(color, 0.7f));
    }

    private static final String[] ICON_SPADE = {
            "....#....",
            "...###...",
            "..#####..",
            ".#######.",
            "#########",
            "#########",
            ".###.###.",
            "....#....",
            "..#####.."
    };
    private static final String[] ICON_HEART = {
            ".##...##.",
            "####.####",
            "#########",
            "#########",
            ".#######.",
            "..#####..",
            "...###...",
            "....#...."
    };
    private static final String[] ICON_DIAMOND = {
            "....#....",
            "...###...",
            "..#####..",
            ".#######.",
            "#########",
            ".#######.",
            "..#####..",
            "...###...",
            "....#...."
    };
    private static final String[] ICON_CLUB = {
            "...###...",
            "..#####..",
            "..#####..",
            "###.#.###",
            "#########",
            "###.#.###",
            "....#....",
            "..#####.."
    };
    private static final String[] ICON_CROWN = {
            "#...#...#",
            "##.###.##",
            "#########",
            "#########",
            ".#######."
    };

    private static BufferedImage generateDurakIcon64() {
        BufferedImage img = newIconCanvas64(0xE8C25B);
        // Back card (left): Ace of Spades
        drawMiniCard64(img, 8, 12, 28, 40, C_PAPER_SH, C_PAPER);
        drawIconGlyph(img, ICON_SPADE, 17, 27, C_BLK);
        drawIconGlyph(img, new String[]{".#.", "#.#", "###", "#.#", "#.#"}, 11, 15, C_BLK);
        // Front card (right): Ace of Hearts with gold border
        drawMiniCard64(img, 26, 10, 30, 42, C_FRAME_GOLD, C_PAPER_HI);
        drawIconGlyph(img, ICON_HEART, 36, 27, C_RED);
        drawIconGlyph(img, new String[]{".#.", "#.#", "###", "#.#", "#.#"}, 30, 14, C_RED);
        drawSparkle64(img, 12, 8, C_FRAME_GOLD_HI);
        drawSparkle64(img, 54, 14, C_FRAME_GOLD_HI);
        return img;
    }

    private static BufferedImage generateQosIcon64() {
        BufferedImage img = newIconCanvas64(0x6A3A8C);
        drawMiniCard64(img, 15, 7, 34, 48, C_FRAME_GOLD, C_PAPER_HI);
        // Dark inner portrait frame
        drawBox(img, 20, 15, 24, 32, C_BLK);
        fillRect(img, 21, 16, 22, 30, 0xFFEDE4CE);
        // Golden crown + royal spade emblem
        drawIconGlyph(img, ICON_CROWN, 27, 19, C_FRAME_GOLD);
        drawIconGlyph(img, ICON_SPADE, 27, 28, C_BLK);
        // Crisp 'Q' in corners
        String[] glyphQ = {"###", "#.#", "#.#", "###", "..#"};
        drawIconGlyph(img, glyphQ, 18, 10, C_BLK);
        drawIconGlyph(img, glyphQ, 43, 47, C_BLK);
        drawSparkle64(img, 10, 20, 0xFFD99BFF);
        drawSparkle64(img, 54, 42, C_FRAME_GOLD_HI);
        return img;
    }

    private static BufferedImage generateDevyatkaIcon64() {
        BufferedImage img = newIconCanvas64(0xE05246);
        // Left card (8♦)
        drawMiniCard64(img, 5, 16, 22, 34, C_PAPER_SH, C_PAPER);
        drawIconGlyph(img, new String[]{"###", "#.#", "###", "#.#", "###"}, 8, 19, C_RED);
        // Right card (10♦)
        drawMiniCard64(img, 37, 16, 22, 34, C_PAPER_SH, C_PAPER);
        drawIconGlyph(img, new String[]{"#.#", "#.#", "#.#", "#.#", "#.#"}, 49, 19, C_RED);
        // Center hero card (9♦)
        drawMiniCard64(img, 17, 9, 30, 44, C_FRAME_GOLD, C_PAPER_HI);
        drawIconGlyph(img, new String[]{"###", "#.#", "###", "..#", "###"}, 21, 13, C_RED);
        drawIconGlyph(img, ICON_DIAMOND, 27, 26, C_RED);
        drawIconGlyph(img, new String[]{"###", "#.#", "###", "..#", "###"}, 40, 44, C_RED);
        drawSparkle64(img, 12, 10, C_FRAME_GOLD_HI);
        drawSparkle64(img, 52, 12, C_FRAME_GOLD_HI);
        return img;
    }

    private static BufferedImage generateChestIcon64() {
        BufferedImage img = newIconCanvas64(0xE5B54A);
        // Two fanned cards peeking out of the chest
        drawMiniCard64(img, 14, 7, 20, 26, C_PAPER_SH, C_PAPER);
        drawIconGlyph(img, ICON_DIAMOND, 19, 14, C_RED);
        drawMiniCard64(img, 30, 6, 20, 26, C_FRAME_GOLD, C_PAPER_HI);
        drawIconGlyph(img, ICON_SPADE, 35, 13, C_BLK);

        // Wooden treasure chest body
        fillRect(img, 10, 28, 44, 26, 0xFF7A4B24);
        fillRect(img, 12, 30, 40, 8, 0xFF945D2E);
        fillRect(img, 12, 40, 40, 12, 0xFF663D1C);
        drawBox(img, 10, 28, 44, 26, C_OUTLINE);
        // Horizontal seam & gold iron bands
        fillRect(img, 11, 38, 42, 2, C_OUTLINE);
        fillRect(img, 16, 29, 4, 24, C_FRAME_GOLD);
        fillRect(img, 44, 29, 4, 24, C_FRAME_GOLD);
        // Central golden lock clasp
        fillRect(img, 28, 34, 8, 10, C_FRAME_GOLD_HI);
        drawBox(img, 28, 34, 8, 10, C_FRAME_GOLD_DK);
        fillRect(img, 31, 38, 2, 3, C_OUTLINE);
        drawSparkle64(img, 10, 14, C_FRAME_GOLD_HI);
        drawSparkle64(img, 54, 18, C_FRAME_GOLD_HI);
        return img;
    }

    private static BufferedImage generateKozelIcon64() {
        BufferedImage img = newIconCanvas64(0x9A5CFF);
        // Back card: Q♣
        drawMiniCard64(img, 9, 12, 28, 40, 0xFF9B6BFF, C_PAPER);
        drawIconGlyph(img, new String[]{"###", "#.#", "#.#", "###", "..#"}, 12, 15, C_BLK);
        drawIconGlyph(img, ICON_CLUB, 18, 28, C_BLK);
        // Front hero card: 6♣ (Top Trump with enchanted violet-gold frame)
        drawMiniCard64(img, 25, 9, 31, 44, C_FRAME_GOLD_HI, C_PAPER_HI);
        drawBox(img, 27, 11, 27, 40, 0xFF8C52FF);
        drawIconGlyph(img, new String[]{"###", "#..", "###", "#.#", "###"}, 30, 14, C_BLK);
        drawIconGlyph(img, ICON_CLUB, 36, 27, C_BLK);
        drawIconGlyph(img, new String[]{"###", "#..", "###", "#.#", "###"}, 47, 44, C_BLK);
        drawSparkle64(img, 14, 8, 0xFFD99BFF);
        drawSparkle64(img, 55, 11, C_FRAME_GOLD_HI);
        return img;
    }

    private static BufferedImage generatePokerIcon64() {
        BufferedImage img = newIconCanvas64(0xE8B84A);
        // Back card: A♠
        drawMiniCard64(img, 7, 12, 27, 39, C_FRAME_GOLD_HI, C_PAPER);
        drawIconGlyph(img, new String[]{".#.", "#.#", "###", "#.#", "#.#"}, 10, 15, C_BLK);
        drawIconGlyph(img, ICON_SPADE, 16, 26, C_BLK);
        // Front card: A♥
        drawMiniCard64(img, 24, 9, 29, 41, C_FRAME_GOLD_HI, C_PAPER_HI);
        drawIconGlyph(img, new String[]{".#.", "#.#", "###", "#.#", "#.#"}, 27, 12, C_RED);
        drawIconGlyph(img, ICON_HEART, 34, 24, C_RED);
        // Foreground casino chip (crimson & gold rim) at bottom-right
        int cx = 44, cy = 46, r = 11;
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                int d2 = dx * dx + dy * dy;
                if (d2 <= r * r) {
                    int px = cx + dx;
                    int py = cy + dy;
                    if (px >= 0 && px < 64 && py >= 0 && py < 64) {
                        int col;
                        if (d2 >= (r - 2) * (r - 2)) {
                            boolean stripe = (Math.abs(dx) <= 2 || Math.abs(dy) <= 2);
                            col = stripe ? 0xFFF5E6C4 : 0xFFB82828;
                        } else if (d2 >= (r - 5) * (r - 5)) {
                            col = 0xFFD93838;
                        } else {
                            col = 0xFFF2D27A;
                        }
                        img.setRGB(px, py, col);
                    }
                }
            }
        }
        drawSparkle64(img, 14, 7, C_FRAME_GOLD_HI);
        drawSparkle64(img, 55, 13, 0xFFFFE599);
        return img;
    }
}
