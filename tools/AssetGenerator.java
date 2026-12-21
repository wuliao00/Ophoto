import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * Ophoto 参考图库生成器（构建期，纯 JDK，无第三方依赖）。
 *
 * 把母版照片（assets/demo + assets/reference_masters）按 6 种常用画幅
 * （2.39:1 / 16:9 / 3:2 / 4:3 / 1:1 / 4:5）中心裁切并放大到 2600–3600px 宽，
 * 以高质量 JPEG 输出到构建目录的 reference/ 下，最终进入 APK 的 assets，
 * 供取景器「参考图叠层」在任意画幅下严丝合缝对位（见 ReferenceOverlay.kt）。
 *
 * 在这里生成而不是把成品提交进仓库：母版只有约 8MB，成品约 165MB，
 * 仓库不背膨胀；任何人克隆后跑一次构建即可得到完整图库。
 *
 * 用法: java AssetGenerator.java <outputDir> <assetsDir>
 */
public class AssetGenerator {

    record Variant(String suffix, double ratio, int targetWidth) {}

    static final Variant[] VARIANTS = {
        new Variant("_239", 2.39, 3600),
        new Variant("_169", 16.0 / 9.0, 3600),
        new Variant("_3x2", 1.5, 3400),
        new Variant("_43", 4.0 / 3.0, 3000),
        new Variant("_1x1", 1.0, 2600),
        new Variant("_45", 0.8, 2600),
    };

    static final float JPEG_QUALITY = 0.94f;

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("usage: AssetGenerator <outputDir> <assetsDir>");
            System.exit(2);
        }
        Path outDir = Path.of(args[0]).toAbsolutePath();
        Path assetsDir = Path.of(args[1]).toAbsolutePath();
        Path refOut = outDir.resolve("reference");
        Files.createDirectories(refOut);

        List<Path> sources = new ArrayList<>();
        collectJpgs(assetsDir.resolve("demo"), sources);
        collectJpgs(assetsDir.resolve("reference_masters"), sources);
        Collections.sort(sources);
        if (sources.isEmpty()) {
            System.err.println("AssetGenerator: no source photos under " + assetsDir);
            System.exit(1);
        }

        List<Callable<Long>> jobs = new ArrayList<>();
        for (Path src : sources) {
            String slug = slugOf(src);
            for (Variant v : VARIANTS) {
                Path dst = refOut.resolve(slug + v.suffix() + ".jpg");
                jobs.add(() -> renderOne(src, dst, v));
            }
        }

        int threads = Math.max(2, Runtime.getRuntime().availableProcessors());
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        long totalBytes = 0L;
        try {
            List<Future<Long>> futures = new ArrayList<>();
            for (Callable<Long> job : jobs) futures.add(pool.submit(job));
            for (Future<Long> f : futures) totalBytes += f.get();
        } finally {
            pool.shutdown();
        }

        String manifest = "sources=" + sources.size()
            + "\nvariants=" + VARIANTS.length
            + "\nfiles=" + jobs.size()
            + "\nbytes=" + totalBytes + "\n";
        Files.writeString(refOut.resolve("MANIFEST.txt"), manifest);
        System.out.println("AssetGenerator: " + sources.size() + " sources x "
            + VARIANTS.length + " variants = " + jobs.size() + " files, "
            + (totalBytes / (1024L * 1024L)) + " MiB -> " + refOut);
    }

    private static void collectJpgs(Path dir, List<Path> out) {
        if (!Files.isDirectory(dir)) return;
        try (var stream = Files.list(dir)) {
            stream.filter(p -> {
                String n = p.getFileName().toString().toLowerCase();
                return n.endsWith(".jpg") || n.endsWith(".jpeg");
            }).forEach(out::add);
        } catch (Exception e) {
            System.err.println("AssetGenerator: cannot list " + dir + ": " + e);
        }
    }

    private static String slugOf(Path src) {
        String name = src.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static long renderOne(Path src, Path dst, Variant v) throws Exception {
        BufferedImage image = ImageIO.read(src.toFile());
        if (image == null) {
            System.err.println("AssetGenerator: undecodable " + src);
            return 0L;
        }
        int sw = image.getWidth();
        int sh = image.getHeight();

        // 中心裁切到目标画幅
        int cropW;
        int cropH;
        int cropX;
        int cropY;
        double srcRatio = (double) sw / (double) sh;
        if (srcRatio > v.ratio()) {
            cropH = sh;
            cropW = (int) Math.round(sh * v.ratio());
            cropX = (sw - cropW) / 2;
            cropY = 0;
        } else {
            cropW = sw;
            cropH = (int) Math.round(sw / v.ratio());
            cropX = 0;
            cropY = (sh - cropH) / 2;
        }

        int outW = v.targetWidth();
        int outH = Math.max(1, (int) Math.round(outW / v.ratio()));
        BufferedImage out = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.drawImage(image, 0, 0, outW, outH, cropX, cropY, cropX + cropW, cropY + cropH, null);
        } finally {
            g.dispose();
        }

        writeJpeg(out, dst.toFile(), JPEG_QUALITY);
        return Files.size(dst);
    }

    private static void writeJpeg(BufferedImage image, File out, float quality) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        try {
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(quality);
            }
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
                writer.setOutput(ios);
                writer.write(null, new IIOImage(image, null, null), param);
            }
        } finally {
            writer.dispose();
        }
    }
}
