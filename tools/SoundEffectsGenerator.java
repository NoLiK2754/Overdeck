import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/**
 * Synthesizes 5 crisp, realistic tabletop playing-card foley sound effects (44.1 kHz mono WAV):
 *  - card_play: snappy paper flick + warm wooden/felt tabletop thud
 *  - card_draw: smooth dry paper slide off a deck
 *  - card_shuffle: realistic cascading riffle shuffle
 *  - card_sweep: lush multi-card sweep across green felt (Bito / Take)
 *  - card_select: subtle delicate paper tap for selecting a card
 */
public class SoundEffectsGenerator {
    private static final int SR = 44100;

    public static void main(String[] args) throws IOException {
        String outDir = args.length > 0 ? args[0] : ".";
        new File(outDir).mkdirs();

        writeWav(new File(outDir, "card_play.wav"), genCardPlay());
        writeWav(new File(outDir, "card_draw.wav"), genCardDraw());
        writeWav(new File(outDir, "card_shuffle.wav"), genCardShuffle());
        writeWav(new File(outDir, "card_sweep.wav"), genCardSweep());
        writeWav(new File(outDir, "card_select.wav"), genCardSelect());
        System.out.println("Generated 5 card foley WAVs in " + outDir);
    }

    private static double[] genCardPlay() {
        int n = (int) (0.20 * SR);
        double[] s = new double[n];
        Random rng = new Random(1001);

        // 1. Crisp paper snap transient (0..55ms) using bandpass-shaped noise
        double lp = 0, hp = 0, prev = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double white = rng.nextDouble() * 2.0 - 1.0;
            // Bandpass ~1.8kHz - 5.5kHz for crisp cardstock snap
            lp += 0.42 * (white - lp);
            hp = lp - prev * 0.72;
            prev = lp;

            double snapEnv = Math.exp(-t * 68.0) * Math.min(1.0, t / 0.002);
            double airWhoosh = Math.exp(-Math.pow((t - 0.014) / 0.012, 2)) * 0.35;

            // 2. Soft felt-on-oak thud (starts at 16ms)
            double thud = 0;
            if (t >= 0.014) {
                double td = t - 0.014;
                double freq = 145.0 * Math.exp(-td * 24.0) + 62.0;
                thud = Math.sin(2.0 * Math.PI * freq * td) * Math.exp(-td * 42.0) * 0.48;
            }

            s[i] = hp * (snapEnv * 0.95 + airWhoosh) + thud;
        }
        return normalize(s, 0.88);
    }

    private static double[] genCardDraw() {
        int n = (int) (0.24 * SR);
        double[] s = new double[n];
        Random rng = new Random(2002);

        double lp = 0, lp2 = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double white = rng.nextDouble() * 2.0 - 1.0;
            lp += 0.55 * (white - lp);
            lp2 += 0.14 * (lp - lp2);
            double band = lp - lp2; // bright silky paper slide

            // Smooth rising-then-falling friction envelope + subtle flick at release (0.14s)
            double slideEnv = Math.sin(Math.min(1.0, t / 0.19) * Math.PI) * Math.exp(-t * 4.5);
            double flick = Math.exp(-Math.pow((t - 0.145) / 0.011, 2)) * 0.55;
            s[i] = band * (slideEnv * 0.85 + flick);
        }
        return normalize(s, 0.82);
    }

    private static double[] genCardShuffle() {
        int n = (int) (0.68 * SR);
        double[] s = new double[n];
        Random rng = new Random(3003);

        // 18 rapid cascading cardstock riffle clicks + soft closing tap
        int clicks = 18;
        for (int c = 0; c < clicks; c++) {
            double progress = (double) c / (clicks - 1);
            // Slight natural acceleration in the middle of the riffle
            double startSec = 0.02 + progress * 0.44 + (rng.nextDouble() - 0.5) * 0.006;
            int start = (int) (startSec * SR);
            int len = (int) (0.032 * SR);
            double amp = 0.55 + 0.45 * Math.sin(progress * Math.PI);
            double lp = 0, prev = 0;
            for (int i = 0; i < len && start + i < n; i++) {
                double t = (double) i / SR;
                double w = rng.nextDouble() * 2.0 - 1.0;
                lp += 0.48 * (w - lp);
                double bp = lp - prev * 0.78;
                prev = lp;
                double env = Math.exp(-t * 145.0) * Math.min(1.0, t / 0.0012);
                double body = Math.sin(2.0 * Math.PI * (240.0 + c * 9.0) * t) * Math.exp(-t * 160.0) * 0.18;
                s[start + i] += (bp * 0.9 + body) * env * amp;
            }
        }
        // Final deck square-up tap at 0.54s
        int tapStart = (int) (0.53 * SR);
        for (int i = 0; i < (int) (0.12 * SR) && tapStart + i < n; i++) {
            double t = (double) i / SR;
            double thud = Math.sin(2.0 * Math.PI * (120.0 * Math.exp(-t * 25.0) + 55.0) * t) * Math.exp(-t * 45.0) * 0.55;
            s[tapStart + i] += thud;
        }
        return normalize(s, 0.85);
    }

    private static double[] genCardSweep() {
        int n = (int) (0.36 * SR);
        double[] s = new double[n];
        Random rng = new Random(4004);

        double lp = 0, lp2 = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double w = rng.nextDouble() * 2.0 - 1.0;
            // Sweeping felt friction: cutoff rises then falls
            double alpha = 0.18 + 0.35 * Math.sin(Math.min(1.0, t / 0.32) * Math.PI);
            lp += alpha * (w - lp);
            lp2 += 0.06 * (lp - lp2);
            double felt = lp - lp2;

            double env = Math.pow(Math.sin(Math.min(1.0, t / 0.34) * Math.PI), 1.3);
            // Soft gather thump near end
            double gather = 0;
            if (t >= 0.22) {
                double td = t - 0.22;
                gather = Math.sin(2.0 * Math.PI * 105.0 * td) * Math.exp(-td * 38.0) * 0.32;
            }
            s[i] = felt * env * 0.95 + gather;
        }
        return normalize(s, 0.82);
    }

    private static double[] genCardSelect() {
        int n = (int) (0.09 * SR);
        double[] s = new double[n];
        Random rng = new Random(5005);

        double lp = 0, prev = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double w = rng.nextDouble() * 2.0 - 1.0;
            lp += 0.50 * (w - lp);
            double bp = lp - prev * 0.80;
            prev = lp;
            double env = Math.exp(-t * 110.0) * Math.min(1.0, t / 0.0015);
            double tick = Math.sin(2.0 * Math.PI * 520.0 * t) * Math.exp(-t * 140.0) * 0.22;
            s[i] = (bp * 0.75 + tick) * env;
        }
        return normalize(s, 0.70);
    }

    private static double[] normalize(double[] buf, double targetPeak) {
        double max = 0.0001;
        for (double v : buf) {
            max = Math.max(max, Math.abs(v));
        }
        double scale = targetPeak / max;
        double[] out = new double[buf.length];
        int fade = Math.min(buf.length / 8, SR / 200);
        for (int i = 0; i < buf.length; i++) {
            double g = 1.0;
            if (i < fade) g = (double) i / fade;
            else if (i >= buf.length - fade) g = (double) (buf.length - 1 - i) / fade;
            out[i] = Math.tanh(buf[i] * scale) * g;
        }
        return out;
    }

    private static void writeWav(File file, double[] mono) throws IOException {
        int dataSize = mono.length * 2;
        ByteBuffer hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        hdr.put("RIFF".getBytes());
        hdr.putInt(36 + dataSize);
        hdr.put("WAVE".getBytes());
        hdr.put("fmt ".getBytes());
        hdr.putInt(16);
        hdr.putShort((short) 1);
        hdr.putShort((short) 1); // Mono
        hdr.putInt(SR);
        hdr.putInt(SR * 2);
        hdr.putShort((short) 2);
        hdr.putShort((short) 16);
        hdr.put("data".getBytes());
        hdr.putInt(dataSize);

        byte[] pcm = new byte[dataSize];
        for (int i = 0; i < mono.length; i++) {
            short v = (short) Math.max(-32767, Math.min(32767, Math.round(mono[i] * 32767.0)));
            pcm[i * 2] = (byte) (v & 0xFF);
            pcm[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(hdr.array());
            fos.write(pcm);
        }
    }
}
