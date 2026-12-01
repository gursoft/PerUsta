import com.perustasi.core.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class DetectTest {
    public static void main(String[] args) throws Exception {
        TileDetector.DEBUG = args.length > 1; TileDetector det = new TileDetector(new DigitTemplates(new AwtGlyphRenderer()));
        File dir = new File(args[0]);
        File[] pngs = dir.listFiles((d, n) -> n.endsWith(".png"));
        Arrays.sort(pngs);
        int totalT = 0, found = 0, correct = 0, falsePos = 0;
        for (File f : pngs) {
            BufferedImage im = ImageIO.read(f);
            int w = im.getWidth(), h = im.getHeight();
            int[] px = im.getRGB(0, 0, w, h, null, 0, w);
            long t0 = System.nanoTime();
            TileDetector.Result r = det.detect(px, w, h);
            long ms = (System.nanoTime() - t0) / 1000000;
            File tf = new File(f.getPath().replace(".png", ".txt")); List<String> truth = tf.exists() ? Files.readAllLines(tf.toPath()) : new ArrayList<String>();
            // gerçek sıra: satır, sütun
            List<String> exp = new ArrayList<>();
            for (String l : truth) { String[] p = l.split(" "); exp.add(p[2]); }
            List<String> got = new ArrayList<>();
            for (TileDetector.DetectedTile t : r.tiles) got.add(t.fake ? "F" : (t.color < 0 ? "?" : "RYBK".substring(t.color, t.color + 1)) + (t.number == 0 ? "?" : t.number));
            if (System.getProperty("dump") != null) {
                java.awt.image.BufferedImage o = new BufferedImage(r.width, r.height, BufferedImage.TYPE_INT_RGB);
                o.setRGB(0, 0, r.width, r.height, r.pixels, 0, r.width);
                java.awt.Graphics2D g = o.createGraphics();
                g.setColor(java.awt.Color.GREEN); g.setStroke(new java.awt.BasicStroke(2));
                int k = 0;
                for (TileDetector.DetectedTile t : r.tiles) { g.drawRect(t.x, t.y, t.w, t.h); g.setColor(java.awt.Color.MAGENTA); g.drawString((k++) + ":" + got.get(k-1), t.x + 2, t.y + 12); g.setColor(java.awt.Color.GREEN); }
                g.dispose();
                ImageIO.write(o, "png", new File("/tmp/dump_" + f.getName()));
            }
            int ok = 0;
            int n = Math.min(exp.size(), got.size());
            // sıra korunuyorsa pozisyon bazlı karşılaştır
            for (int i = 0; i < n; i++) if (exp.get(i).equals(got.get(i))) ok++;
            if (exp.isEmpty()) { System.out.println(f.getName()+" tiles="+r.tiles.size()+" angle="+r.levelAngleDeg+" got="+got); continue; } totalT += exp.size(); found += r.tiles.size(); correct += ok;
            System.out.printf("%s tiles=%d/%d correct=%d angle=%.1f %dms%n", f.getName(), r.tiles.size(), exp.size(), ok, r.levelAngleDeg, ms);
            if (ok < exp.size()) { System.out.println("  exp: " + exp); System.out.println("  got: " + got); }
        }
        if (totalT>0) System.out.printf("TOPLAM: bulunan %d/%d, doğru %d (%.0f%%)%n", found, totalT, correct, 100.0 * correct / totalT);
    }
}
