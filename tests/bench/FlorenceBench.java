package app.buddy.assistant;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import javax.imageio.ImageIO;

/** One memory configuration per JVM: FlorenceBench modelDir side lean staged images... */
public class FlorenceBench {
    private static long kb(String key) throws Exception {
        for (String l : Files.readAllLines(new File("/proc/self/status").toPath())) {
            if (l.startsWith(key)) return Long.parseLong(l.replaceAll("[^0-9]", ""));
        }
        return 0;
    }

    public static void main(String[] args) throws Exception {
        FlorenceCore.side = Integer.parseInt(args[1]);
        FlorenceCore.lean = Boolean.parseBoolean(args[2]);
        FlorenceCore.staged = Boolean.parseBoolean(args[3]);
        ai.onnxruntime.OrtEnvironment.getEnvironment();
        long base = kb("VmRSS");
        try (FlorenceCore f = new FlorenceCore(new File(args[0]), 4)) {
            for (int i = 4; i < args.length; i++) {
                BufferedImage src = ImageIO.read(new File(args[i]));
                int side = FlorenceCore.side;
                BufferedImage img = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.drawImage(src, 0, 0, side, side, null);
                g.dispose();
                long t = System.nanoTime();
                float[] seen = f.see(img.getRGB(0, 0, side, side, null, 0, side));
                long t1 = System.nanoTime();
                String text = f.ask(seen, FlorenceCore.DETAILED, 160, t1 + 120_000_000_000L);
                long t2 = System.nanoTime();
                String where = args[i].contains("messi") ? f.ask(seen, FlorenceCore.locatePrompt("ball"), 40, t2 + 60_000_000_000L) : "";
                System.out.println("BENCH   " + new File(args[i]).getName() + " see " + (t1 - t) / 1000000 + " ms, ask "
                        + (t2 - t1) / 1000000 + " ms: " + text + " " + where);
            }
            System.out.println("BENCH peak +" + (kb("VmHWM") - base) / 1024 + " MB, held afterwards +" + (kb("VmRSS") - base) / 1024 + " MB");
        }
    }
}
