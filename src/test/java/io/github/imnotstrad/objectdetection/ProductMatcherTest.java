package io.github.imnotstrad.objectdetection;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ProductMatcherTest {

    private static final Path REFS = Path.of("refs");

    @BeforeAll
    static void loadOpenCv() {
        nu.pattern.OpenCV.loadLocally();
    }

    @Test
    void recognizesPhoneFromTransformedReference() throws Exception {
        Path reference = REFS.resolve("realme-narzo-70x/gsmarena-2.jpg");
        Assumptions.assumeTrue(Files.isRegularFile(reference), "local reference photos are not committed");

        BufferedImage image = ImageIO.read(reference.toFile());
        BufferedImage phone = image.getSubimage(0, 0, image.getWidth() / 2, image.getHeight());

        try (ProductMatcher matcher = ProductMatcher.load(REFS)) {
            assertEquals("realme narzo 70x", matcher.identify(transform(phone, 8, 0.8), 67));
        }
    }

    @Test
    void recognizesBackpackFromTransformedReference() throws Exception {
        Path reference = REFS.resolve("wesley-spartan-45l/flipkart-1.jpg");
        Assumptions.assumeTrue(Files.isRegularFile(reference), "local reference photos are not committed");

        BufferedImage image = ImageIO.read(reference.toFile());

        try (ProductMatcher matcher = ProductMatcher.load(REFS)) {
            assertEquals("Wesley Spartan 45L", matcher.identify(transform(image, 6, 0.7), 24));
        }
    }

    @Test
    void leavesUnknownObjectsAlone() {
        BufferedImage blank = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = blank.createGraphics();
        g.setColor(new Color(120, 120, 120));
        g.fillRect(0, 0, 200, 200);
        g.dispose();

        try (ProductMatcher matcher = ProductMatcher.load(REFS)) {
            assertNull(matcher.identify(blank, 67));
            assertNull(matcher.identify(blank, 24));
        }
    }

    private static BufferedImage transform(BufferedImage image, double degrees, double scale) {
        int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight() * scale));
        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = output.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.translate(width / 2.0, height / 2.0);
            g.rotate(Math.toRadians(degrees));
            g.scale(scale, scale);
            g.drawImage(image, -image.getWidth() / 2, -image.getHeight() / 2, null);
        } finally {
            g.dispose();
        }
        return output;
    }
}
