import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * Utility for generating {@code *_emissive.png} masks from dark/neon pixel-art deck textures.
 * Extracts bright neon or near-white pixels into a transparent RGBA mask of identical dimensions.
 *
 * Usage:
 *   javac tools/EmissiveMaskGenerator.java
 *   java -cp tools EmissiveMaskGenerator src/main/resources/assets/overdeck/textures/gui/decks/<style_id>
 */
public final class EmissiveMaskGenerator {
    private static final float MIN_BRIGHTNESS = 0.58f;
    private static final float MIN_NEON_SATURATION = 0.45f;
    private static final float WHITE_HIGHLIGHT_BRIGHTNESS = 0.85f;

    public static void main(String[] args) throws IOException {
        if (args.length < 1) {
            System.err.println("Usage: EmissiveMaskGenerator <deck_textures_dir>");
            System.exit(1);
        }
        File dir = new File(args[0]);
        if (!dir.isDirectory()) {
            System.err.println("Not a directory: " + dir.getAbsolutePath());
            System.exit(1);
        }
        File[] files = dir.listFiles((d, name) ->
                name.endsWith(".png") && !name.endsWith("_emissive.png"));
        if (files == null || files.length == 0) {
            System.out.println("No base PNG files found in " + dir.getAbsolutePath());
            return;
        }
        int generated = 0;
        for (File f : files) {
            BufferedImage src = ImageIO.read(f);
            if (src == null) {
                continue;
            }
            BufferedImage mask = extractEmissiveMask(src);
            String outName = f.getName().substring(0, f.getName().length() - 4) + "_emissive.png";
            ImageIO.write(mask, "PNG", new File(dir, outName));
            generated++;
        }
        System.out.println("Generated " + generated + " emissive mask(s) in " + dir.getAbsolutePath());
    }

    private static BufferedImage extractEmissiveMask(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage mask = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        float[] hsb = new float[3];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = src.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a < 16) {
                    continue;
                }
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                Color.RGBtoHSB(r, g, b, hsb);
                float sat = hsb[1];
                float bri = hsb[2];
                boolean isNeon = bri >= MIN_BRIGHTNESS && sat >= MIN_NEON_SATURATION;
                boolean isWhiteHighlight = bri >= WHITE_HIGHLIGHT_BRIGHTNESS;
                if (isNeon || isWhiteHighlight) {
                    mask.setRGB(x, y, argb);
                }
            }
        }
        return mask;
    }
}
