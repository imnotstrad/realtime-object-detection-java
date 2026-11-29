package io.github.imnotstrad.objectdetection;

import io.github.inference4j.vision.BoundingBox;
import io.github.inference4j.vision.Detection;
import org.opencv.calib3d.Calib3d;
import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.DMatch;
import org.opencv.core.KeyPoint;
import org.opencv.core.Mat;
import org.opencv.core.MatOfDMatch;
import org.opencv.core.MatOfKeyPoint;
import org.opencv.core.MatOfPoint2f;
import org.opencv.core.Point;
import org.opencv.features2d.BFMatcher;
import org.opencv.features2d.ORB;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Relabels COCO phone/backpack boxes with a known product by matching reference photos.
 * References live in refs/ and are optional; without them the detector labels stay generic.
 */
final class ProductMatcher implements AutoCloseable {

    private static final int BACKPACK = 24;
    private static final int CELL_PHONE = 67;
    private static final int MAX_CROP = 400;
    private static final int MIN_CROP = 40;
    private static final double RATIO = 0.75;
    private static final int MIN_GOOD_MATCHES = 12;
    private static final int MIN_INLIERS = 8;

    static {
        nu.pattern.OpenCV.loadLocally();
    }

    private final ORB orb = ORB.create(500);
    private final BFMatcher matcher = BFMatcher.create(Core.NORM_HAMMING, false);
    private final List<Product> products;

    private ProductMatcher(List<Product> products) {
        this.products = products;
    }

    static ProductMatcher load(Path root) {
        ProductMatcher matcher = new ProductMatcher(new ArrayList<>());
        matcher.addProduct("realme narzo 70x", CELL_PHONE, root.resolve("realme-narzo-70x"));
        matcher.addProduct("Wesley Spartan 45L", BACKPACK, root.resolve("wesley-spartan-45l"));
        return matcher;
    }

    private void addProduct(String label, int classIndex, Path directory) {
        List<Reference> references = loadReferences(directory);
        if (!references.isEmpty()) {
            products.add(new Product(label, classIndex, references));
        }
    }

    /** Replaces the label of matching detections; untouched detections are returned as-is. */
    List<Detection> relabel(BufferedImage frame, List<Detection> detections) {
        if (products.isEmpty()) {
            return detections;
        }
        List<Detection> result = new ArrayList<>(detections.size());
        for (Detection detection : detections) {
            String product = identify(frame, detection);
            result.add(product == null ? detection
                    : new Detection(detection.box(), product, detection.classIndex(), detection.confidence()));
        }
        return result;
    }

    private String identify(BufferedImage frame, Detection detection) {
        if (detection.confidence() < 0.5f || !hasProductFor(detection.classIndex())) {
            return null;
        }
        try {
            BufferedImage crop = crop(frame, detection.box());
            return crop == null ? null : identify(crop, detection.classIndex());
        } catch (Throwable error) {
            return null;
        }
    }

    String identify(BufferedImage crop, int classIndex) {
        if (crop.getWidth() < MIN_CROP || crop.getHeight() < MIN_CROP) {
            return null;
        }
        Mat gray = toGrayMat(resize(crop));
        MatOfKeyPoint keypoints = new MatOfKeyPoint();
        Mat descriptors = new Mat();
        try {
            orb.detectAndCompute(gray, new Mat(), keypoints, descriptors);
            if (descriptors.empty()) {
                return null;
            }
            KeyPoint[] points = keypoints.toArray();
            String best = null;
            int bestInliers = MIN_INLIERS;
            for (Product product : products) {
                if (product.classIndex() != classIndex) {
                    continue;
                }
                for (Reference reference : product.references()) {
                    int inliers = inliers(descriptors, points, reference);
                    if (inliers > bestInliers) {
                        bestInliers = inliers;
                        best = product.label();
                    }
                }
            }
            return best;
        } finally {
            gray.release();
            keypoints.release();
            descriptors.release();
        }
    }

    private boolean hasProductFor(int classIndex) {
        for (Product product : products) {
            if (product.classIndex() == classIndex) {
                return true;
            }
        }
        return false;
    }

    private int inliers(Mat queryDescriptors, KeyPoint[] queryPoints, Reference reference) {
        List<MatOfDMatch> matches = new ArrayList<>();
        matcher.knnMatch(queryDescriptors, reference.descriptors(), matches, 2);
        List<Point> from = new ArrayList<>();
        List<Point> to = new ArrayList<>();
        for (MatOfDMatch match : matches) {
            DMatch[] pair = match.toArray();
            match.release();
            if (pair.length < 2) {
                continue;
            }
            if (pair[0].distance < RATIO * pair[1].distance) {
                from.add(queryPoints[pair[0].queryIdx].pt);
                to.add(reference.points()[pair[0].trainIdx].pt);
            }
        }
        if (from.size() < MIN_GOOD_MATCHES) {
            return 0;
        }

        MatOfPoint2f source = new MatOfPoint2f(from.toArray(new Point[0]));
        MatOfPoint2f target = new MatOfPoint2f(to.toArray(new Point[0]));
        Mat mask = new Mat();
        try {
            Mat homography = Calib3d.findHomography(source, target, Calib3d.RANSAC, 5.0, mask);
            int inliers = homography.empty() ? 0 : Core.countNonZero(mask);
            homography.release();
            return inliers;
        } finally {
            source.release();
            target.release();
            mask.release();
        }
    }

    private List<Reference> loadReferences(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files
                    .filter(Files::isRegularFile)
                    .filter(path -> path.toString().toLowerCase().matches(".*\\.(jpg|jpeg|png)"))
                    .sorted()
                    .map(this::loadReference)
                    .filter(Objects::nonNull)
                    .toList();
        } catch (IOException error) {
            return List.of();
        }
    }

    private Reference loadReference(Path file) {
        Mat gray = Imgcodecs.imread(file.toString(), Imgcodecs.IMREAD_GRAYSCALE);
        if (gray.empty()) {
            return null;
        }
        MatOfKeyPoint keypoints = new MatOfKeyPoint();
        Mat descriptors = new Mat();
        try {
            orb.detectAndCompute(gray, new Mat(), keypoints, descriptors);
            if (descriptors.empty()) {
                return null;
            }
            return new Reference(keypoints.toArray(), descriptors);
        } finally {
            gray.release();
            keypoints.release();
        }
    }

    private static BufferedImage crop(BufferedImage frame, BoundingBox box) {
        int x = clamp(Math.round(box.x1()), 0, frame.getWidth() - 1);
        int y = clamp(Math.round(box.y1()), 0, frame.getHeight() - 1);
        int width = clamp(Math.round(box.x2()) - x, 1, frame.getWidth() - x);
        int height = clamp(Math.round(box.y2()) - y, 1, frame.getHeight() - y);
        if (width < MIN_CROP || height < MIN_CROP) {
            return null;
        }
        return frame.getSubimage(x, y, width, height);
    }

    private static BufferedImage resize(BufferedImage image) {
        int max = Math.max(image.getWidth(), image.getHeight());
        if (max <= MAX_CROP) {
            return image;
        }
        double scale = (double) MAX_CROP / max;
        int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight() * scale));
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        return scaled;
    }

    private static Mat toGrayMat(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] bgr = new byte[width * height * 3];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = image.getRGB(x, y);
                int i = (y * width + x) * 3;
                bgr[i] = (byte) rgb;
                bgr[i + 1] = (byte) (rgb >> 8);
                bgr[i + 2] = (byte) (rgb >> 16);
            }
        }
        Mat mat = new Mat(height, width, CvType.CV_8UC3);
        mat.put(0, 0, bgr);
        Mat gray = new Mat();
        try {
            Imgproc.cvtColor(mat, gray, Imgproc.COLOR_BGR2GRAY);
        } finally {
            mat.release();
        }
        return gray;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    @Override
    public void close() {
        for (Product product : products) {
            for (Reference reference : product.references()) {
                reference.descriptors().release();
            }
        }
    }

    private record Product(String label, int classIndex, List<Reference> references) {
    }

    private record Reference(KeyPoint[] points, Mat descriptors) {
    }
}
