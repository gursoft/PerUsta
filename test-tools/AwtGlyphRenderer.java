import com.perustasi.core.*;
import java.awt.*;
import java.awt.image.BufferedImage;

public class AwtGlyphRenderer implements GlyphRenderer {
    static final String[] FONTS = {"DejaVu Sans", "DejaVu Serif", "Liberation Sans", "Liberation Serif", "DejaVu Sans Mono", "Liberation Mono"};
    public int fontCount() { return FONTS.length; }
    public boolean[] render(int font, int digit, int[] size) {
        int W = 160, H = 220;
        BufferedImage im = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(FONTS[font], Font.BOLD, 150));
        g.setColor(Color.BLACK);
        g.drawString(String.valueOf(digit), 20, 170);
        g.dispose();
        int minx = W, miny = H, maxx = -1, maxy = -1;
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            if (((im.getRGB(x, y) >>> 24) & 255) > 128) { minx = Math.min(minx, x); maxx = Math.max(maxx, x); miny = Math.min(miny, y); maxy = Math.max(maxy, y); }
        }
        if (maxx < 0) return null;
        int w = maxx - minx + 1, h = maxy - miny + 1;
        boolean[] m = new boolean[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) m[y * w + x] = ((im.getRGB(minx + x, miny + y) >>> 24) & 255) > 128;
        size[0] = w; size[1] = h;
        return m;
    }
}
