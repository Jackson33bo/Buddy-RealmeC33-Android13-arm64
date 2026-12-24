package app.buddy.assistant;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** fruits.jpg and messi5.jpg from OpenCV's samples: pictures with no text, so only real understanding passes. */
public class FlorenceHarness {
    private static int failures;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "RESULT ok   " : "RESULT FAIL ") + what);
        if (!ok) failures++;
    }

    public static void main(String[] args) throws Exception {
        String[] expected = {"(?i).*(fruit|orange|apple|lemon|strawberr).*", "(?i).*(soccer|football|ball|player).*"};
        // as the app runs it: lean and staged, at full size and at the small size used on phones with little RAM
        FlorenceCore.lean = true;
        FlorenceCore.staged = true;
        for (int side : new int[]{768, 384}) {
            FlorenceCore.side = side;
            run(args, expected);
        }
        if (failures > 0) System.exit(1);
    }

    private static void run(String[] args, String[] expected) throws Exception {
        System.out.println("side " + FlorenceCore.side);
        long start = System.nanoTime();
        try (FlorenceCore f = new FlorenceCore(new File(args[0]), 4)) {
            System.out.println("loaded in " + (System.nanoTime() - start) / 1000000 + " ms");
            for (int i = 1; i < args.length; i++) {
                BufferedImage src = ImageIO.read(new File(args[i]));
                BufferedImage img = new BufferedImage(FlorenceCore.side, FlorenceCore.side, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.drawImage(src, 0, 0, FlorenceCore.side, FlorenceCore.side, null);
                g.dispose();
                long t = System.nanoTime();
                float[] seen = f.see(img.getRGB(0, 0, FlorenceCore.side, FlorenceCore.side, null, 0, FlorenceCore.side));
                String text = f.ask(seen, FlorenceCore.DETAILED, 160, System.nanoTime() + 120_000_000_000L);
                System.out.println(args[i] + " (" + (System.nanoTime() - t) / 1000000 + " ms): " + text);
                check(text.matches(expected[i - 1]), "describes " + new File(args[i]).getName());
                if (i == 2 && FlorenceCore.side == 768) {
                    String where = f.ask(seen, FlorenceCore.locatePrompt("ball"), 40, System.nanoTime() + 60_000_000_000L);
                    System.out.println("locate ball: " + where);
                    java.util.List<int[]> boxes = FlorenceCore.boxes(where, src.getWidth(), src.getHeight());
                    // the ball is near (361, 312) in messi5.jpg
                    check(!boxes.isEmpty() && Math.abs((boxes.get(0)[0] + boxes.get(0)[2]) / 2 - 361) < 45
                            && Math.abs((boxes.get(0)[1] + boxes.get(0)[3]) / 2 - 312) < 45, "locates the ball");
                }
            }
        }
    }
}
