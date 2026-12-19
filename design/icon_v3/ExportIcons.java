import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

// Run from the repository root with JDK 17: java design/icon_v3/ExportIcons.java
class ExportIcons {
    static final String RES = "app/src/main/res/";
    static final String DESIGN = "design/icon_v3/";
    static BufferedImage wheel;
    static void export(String file, int size, boolean adaptive, boolean round,
                       boolean foreground, boolean background) throws Exception {
        int px = size * 3;
        BufferedImage sheet = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.scale(px / 108., px / 108.);
        if (background) {
            Shape tile = adaptive ? new Rectangle2D.Double(0, 0, 108, 108) :
                round ? new Ellipse2D.Double(0, 0, 108, 108) :
                new RoundRectangle2D.Double(0, 0, 108, 108, 51, 51);
            g.setPaint(new LinearGradientPaint(30, 0, 78, 108,
                new float[]{0, .35f, .74f, 1}, new Color[]{
                    new Color(0x76ebff), new Color(0x119fe9), new Color(0x0471d1), new Color(0x22c9fa)}));
            g.fill(tile);
        }
        if (foreground) {
            int side = adaptive ? 68 : 104;
            int pad = (108 - side) / 2;
            g.drawImage(wheel, pad, pad, side, side, null);
        }
        g.dispose();
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        g = out.createGraphics();
        g.drawImage(sheet.getScaledInstance(size, size, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        g.dispose();
        ImageIO.write(out, "png", new File(file + ".png"));
    }
    public static void main(String[] args) throws Exception {
        wheel = ImageIO.read(new File(DESIGN + "ice_wheel.png"));
        String raw = RES + "drawable-nodpi/";
        export(raw + "ic_launcher_foreground_img", 432, true, false, true, false);
        export(raw + "ic_launcher_background_img", 108, true, false, false, true);
        export(raw + "ic_brand", 192, false, false, true, true);
        export(DESIGN + "app_icon_master", 768, false, false, true, true);
        String[] dpi = {"mdpi","hdpi","xhdpi","xxhdpi","xxxhdpi"};
        int[] sizes = {48,72,96,144,192};
        for (int i = 0; i < dpi.length; i++) {
            String path = RES + "mipmap-" + dpi[i] + "/ic_launcher";
            export(path, sizes[i], false, false, true, true);
            export(path + "_round", sizes[i], false, true, true, true);
        }
    }
}
