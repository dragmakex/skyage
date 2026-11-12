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
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * Builds the Voyage page grain from an ambientCG paper scan (CC0): Paper001, a plain white paper
 * with fibres and tooth in it.
 *
 *     java tools/BuildPassport.java
 *
 * The scan is light grey and photographic; the app draws it over a navy backdrop at low alpha, so
 * all that survives on screen is the fibre. Two things are done here that a phone should never do:
 * the download and the stretch of the scan's contrast onto a full 0–255 range. Contrast is a
 * per-pixel affine map, so the source tile stays tileable and one 1024 px tile covers the screen.
 */
public final class BuildPassport {

    private static final String URL = "https://ambientcg.com/get?file=Paper001_1K-JPG.zip";
    private static final String ENTRY = "Paper001_1K-JPG_Color.jpg";

    /** Mean level of the output plate: bright, because it is drawn at a low alpha. */
    private static final float MEAN = 0.86f;
    /** Standard deviation of the output plate: how hard the fibres read through the alpha. */
    private static final float SPREAD = 0.20f;
    private static final float JPEG_QUALITY = 0.72f;

    public static void main(String[] args) throws Exception {
        Path cache = Path.of("tools/raw/ambientcg");
        Path out = Path.of("app/src/main/assets/passport_grain.jpg");
        Files.createDirectories(cache);

        Path zip = cache.resolve("Paper001_1K-JPG.zip");
        if (!Files.exists(zip)) fetch(zip);
        Path scan = cache.resolve(ENTRY);
        if (!Files.exists(scan)) unzip(zip, scan);

        BufferedImage grain = normalize(ImageIO.read(scan.toFile()));
        writeJpeg(grain, out);
        System.out.printf(
            "wrote %s  %dx%d  %d KB  mean=%.0f%n",
            out, grain.getWidth(), grain.getHeight(), Files.size(out) / 1024, mean(grain));
    }

    private static void fetch(Path zip) throws IOException, InterruptedException {
        HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(URL)).build();
        HttpResponse<InputStream> response =
            http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            throw new IOException("paper scan: HTTP " + response.statusCode());
        }
        try (InputStream body = response.body()) {
            Files.copy(body, zip);
        }
    }

    private static void unzip(Path zip, Path target) throws IOException {
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                if (entry.getName().equals(ENTRY)) {
                    Files.copy(in, target);
                    return;
                }
            }
        }
        throw new IOException(zip + " does not contain " + ENTRY);
    }

    /**
     * Grey, mean [MEAN], standard deviation [SPREAD]: the scan's own contrast is a washed-out
     * mid-grey, and the app only ever sees a few percent of it through the alpha.
     */
    private static BufferedImage normalize(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        float[] luma = new float[w * h];
        double sum = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = src.getRGB(x, y);
                float l = (0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF)
                    + 0.114f * (c & 0xFF)) / 255f;
                luma[y * w + x] = l;
                sum += l;
            }
        }
        float average = (float) (sum / (w * h));
        double variance = 0;
        for (float l : luma) variance += (l - average) * (l - average);
        float deviation = (float) Math.sqrt(variance / (w * h));
        float gain = deviation > 0 ? SPREAD / deviation : 0f;

        int[] px = new int[w * h];
        for (int i = 0; i < luma.length; i++) {
            float v = MEAN + (luma[i] - average) * gain;
            int level = Math.round(Math.max(0f, Math.min(1f, v)) * 255f);
            px[i] = level << 16 | level << 8 | level;
        }
        BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        dst.setRGB(0, 0, w, h, px, 0, w);
        return dst;
    }

    private static double mean(BufferedImage image) {
        long sum = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) sum += image.getRGB(x, y) & 0xFF;
        }
        return sum / (double) (image.getWidth() * image.getHeight());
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
