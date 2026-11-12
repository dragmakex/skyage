import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Builds the quiet mark that sits under an empty state, from NASA GIBS: Earth at Night (2012, VIIRS,
 * Suomi NPP), the public-domain city-lights plate, in equirectangular (EPSG:4326) tiles.
 *
 *     java tools/BuildMarks.java
 *
 * Tiles are cached in `tools/raw/gibs-night/` (gitignored) and the mark is written to
 * `app/src/main/assets/`. Two things happen here that must not happen on a phone: the window is
 * cropped and scaled, and the fade at the top and bottom edges is baked into the alpha channel, so
 * the app only ever draws one decoded bitmap at [MARK_ALPHA] over the surface it sits on.
 *
 * The plate's own colour is dropped. The city lights are warm, and this app has exactly one accent;
 * the mark is mapped to a cool luminance so it never competes with the blue.
 */
public final class BuildMarks {

    private static final String LAYER = "VIIRS_CityLights_2012";
    private static final String TILE_SET = "500m";
    // Same matrix as BuildPlates: level 3 of the 500 m set is 10x5 tiles of 36 degrees.
    private static final int LEVEL = 3;
    private static final int COLS = 10;
    private static final int ROWS = 5;
    private static final int TILE = 512;

    /** The window: Europe, the Mediterranean and the Sahara edge — dense lights, readable small. */
    private static final double WEST = -18.75;
    private static final double EAST = 48.75;
    private static final double SOUTH = 25.1;
    private static final double NORTH = 58.9;

    private static final int OUT_W = 1000;
    private static final int OUT_H = 500;

    /** How much of the source's dark floor is treated as black; the plate's sea is not quite zero. */
    private static final int FLOOR = 10;
    private static final int CEILING = 190;
    private static final double LEVELS = 15;
    private static final int FADE_STEPS = 24;

    public static void main(String[] args) throws Exception {
        Path raw = Path.of("tools/raw/gibs-night");
        Path out = Path.of("app/src/main/assets/night_mark.png");
        Files.createDirectories(raw);

        BufferedImage mosaic = stitch(fetchTiles(raw));
        BufferedImage window = crop(mosaic);
        BufferedImage mark = fade(areaScale(window, OUT_W, OUT_H));
        Files.createDirectories(out.getParent());
        ImageIO.write(mark, "png", out.toFile());
        System.out.printf(
            "wrote %s  %dx%d  %d KB%n",
            out, mark.getWidth(), mark.getHeight(), Files.size(out) / 1024);
    }

    private static BufferedImage[] fetchTiles(Path raw) throws IOException, InterruptedException {
        HttpClient http = HttpClient.newHttpClient();
        BufferedImage[] tiles = new BufferedImage[COLS * ROWS];
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                Path cached = raw.resolve(LEVEL + "_" + row + "_" + col + ".jpg");
                if (!Files.exists(cached)) {
                    String url = "https://gibs.earthdata.nasa.gov/wmts/epsg4326/best/" + LAYER
                        + "/default/" + TILE_SET + "/" + LEVEL + "/" + row + "/" + col + ".jpeg";
                    HttpRequest request = HttpRequest.newBuilder(URI.create(url)).build();
                    HttpResponse<InputStream> response =
                        http.send(request, HttpResponse.BodyHandlers.ofInputStream());
                    if (response.statusCode() != 200) {
                        throw new IOException("tile " + row + "/" + col + ": HTTP " + response.statusCode());
                    }
                    try (InputStream body = response.body()) {
                        Files.copy(body, cached);
                    }
                }
                tiles[row * COLS + col] = ImageIO.read(cached.toFile());
            }
        }
        return tiles;
    }

    /** The tile grid is north-up from -180,90, so row 0 is the north pole strip. */
    private static BufferedImage stitch(BufferedImage[] tiles) {
        BufferedImage mosaic =
            new BufferedImage(COLS * TILE, ROWS * TILE, BufferedImage.TYPE_INT_RGB);
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                BufferedImage tile = tiles[row * COLS + col];
                for (int y = 0; y < TILE; y++) {
                    for (int x = 0; x < TILE; x++) {
                        mosaic.setRGB(col * TILE + x, row * TILE + y, tile.getRGB(x, y));
                    }
                }
            }
        }
        return mosaic;
    }

    private static BufferedImage crop(BufferedImage src) {
        int x0 = (int) Math.round((WEST + 180) / 360 * src.getWidth());
        int x1 = (int) Math.round((EAST + 180) / 360 * src.getWidth());
        int y0 = (int) Math.round((90 - NORTH) / 180 * src.getHeight());
        int y1 = (int) Math.round((90 - SOUTH) / 180 * src.getHeight());
        return src.getSubimage(x0, y0, x1 - x0, y1 - y0);
    }

    /** Box filter: every output pixel averages its whole source cell, so no detail aliases away. */
    private static BufferedImage areaScale(BufferedImage src, int w, int h) {
        BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            int sy0 = y * src.getHeight() / h;
            int sy1 = Math.max(sy0 + 1, (y + 1) * src.getHeight() / h);
            for (int x = 0; x < w; x++) {
                int sx0 = x * src.getWidth() / w;
                int sx1 = Math.max(sx0 + 1, (x + 1) * src.getWidth() / w);
                long r = 0;
                long g = 0;
                long b = 0;
                long n = 0;
                for (int sy = sy0; sy < sy1; sy++) {
                    for (int sx = sx0; sx < sx1; sx++) {
                        int c = src.getRGB(sx, sy);
                        r += (c >> 16) & 0xFF;
                        g += (c >> 8) & 0xFF;
                        b += c & 0xFF;
                        n++;
                    }
                }
                dst.setRGB(x, y, (int) ((r / n) << 16 | (g / n) << 8 | (b / n)));
            }
        }
        return dst;
    }

    /**
     * Drops the warm city-light colour, opens up the plate's contrast, and bakes a soft band of
     * alpha so the two long edges dissolve instead of ending on a rectangle. A photograph cropped
     * into a box reads as a picture; a band that fades reads as the surface it is drawn on.
     */
    private static BufferedImage fade(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            double t = (y + 0.5) / h;
            double band = Math.sin(Math.PI * t);
            double alpha = Math.pow(band, 1.6);
            for (int x = 0; x < w; x++) {
                int c = src.getRGB(x, y);
                double lum = 0.2126 * ((c >> 16) & 0xFF)
                    + 0.7152 * ((c >> 8) & 0xFF)
                    + 0.0722 * (c & 0xFF);
                double level = Math.min(1, Math.max(0, (lum - FLOOR) / (CEILING - FLOOR)));
                level = Math.pow(level, 0.75);
                // Posterised: the plate is a scatter of dots, and a few distinct levels cost a
                // quarter of the file of a smooth ramp nobody can see at this opacity.
                level = Math.round(level * LEVELS) / LEVELS;
                int r = (int) Math.round(level * 190);
                int g = (int) Math.round(level * 214);
                int b = (int) Math.round(level * 255);
                int a = (int) Math.round(alpha * FADE_STEPS) * 255 / FADE_STEPS;
                dst.setRGB(x, y, a << 24 | r << 16 | g << 8 | b);
            }
        }
        return dst;
    }
}
