import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * Builds the globe plate from NASA GIBS: Blue Marble Next Generation, the public-domain MODIS
 * mosaic, at 500 m in equirectangular (EPSG:4326) tiles.
 *
 *     java tools/BuildPlates.java
 *
 * Tiles are cached in `tools/raw/gibs/` (gitignored) and the plate is written to
 * `app/src/main/assets/`. The app only ever decodes the finished plate: stitching and downscaling
 * are build-time work, because doing them on a phone costs a slow first frame.
 */
public final class BuildPlates {

    private static final String LAYER = "BlueMarble_NextGeneration";
    private static final String TILE_SET = "500m";
    // Level 3 of the 500 m matrix is exactly 360x180 degrees in 10x5 tiles of 36 degrees.
    private static final int LEVEL = 3;
    private static final int COLS = 10;
    private static final int ROWS = 5;
    private static final int TILE = 512;

    /** 2:1 equirectangular, which is what the orthographic projection in geo/Globe.kt expects. */
    private static final int OUT_W = 2048;
    private static final int OUT_H = 1024;
    private static final float JPEG_QUALITY = 0.82f;

    public static void main(String[] args) throws Exception {
        Path raw = Path.of("tools/raw/gibs");
        Path out = Path.of("app/src/main/assets/globe_plate.jpg");
        Files.createDirectories(raw);

        BufferedImage mosaic = stitch(fetchTiles(raw));
        BufferedImage plate = areaScale(mosaic, OUT_W, OUT_H);
        writeJpeg(plate, out);
        System.out.printf(
            "wrote %s  %dx%d  %d KB%n",
            out, plate.getWidth(), plate.getHeight(), Files.size(out) / 1024);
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

    /** Box filter: every output pixel averages its whole source cell, so no detail aliases away. */
    private static BufferedImage areaScale(BufferedImage src, int w, int h) {
        BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            int y0 = y * src.getHeight() / h;
            int y1 = Math.max(y0 + 1, (y + 1) * src.getHeight() / h);
            for (int x = 0; x < w; x++) {
                int x0 = x * src.getWidth() / w;
                int x1 = Math.max(x0 + 1, (x + 1) * src.getWidth() / w);
                long r = 0;
                long g = 0;
                long b = 0;
                long n = 0;
                for (int sy = y0; sy < y1; sy++) {
                    for (int sx = x0; sx < x1; sx++) {
                        int c = src.getRGB(sx, sy);
                        r += (c >> 16) & 0xFF;
                        g += (c >> 8) & 0xFF;
                        b += c & 0xFF;
                        n++;
                    }
                }
                px[y * w + x] = (int) ((r / n) << 16 | (g / n) << 8 | (b / n));
            }
        }
        dst.setRGB(0, 0, w, h, px, 0, w);
        return dst;
    }

    private static void writeJpeg(BufferedImage image, Path out) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        ImageWriter writer = writers.next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(JPEG_QUALITY);
        Files.createDirectories(out.getParent());
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(out.toFile())) {
            writer.setOutput(stream);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
    }
}
