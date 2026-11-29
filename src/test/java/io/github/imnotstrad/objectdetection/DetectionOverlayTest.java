package io.github.imnotstrad.objectdetection;

import io.github.inference4j.vision.BoundingBox;
import io.github.inference4j.vision.Detection;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class DetectionOverlayTest {

    @Test
    void drawsBoxWithoutTouchingTheRestOfTheImage() {
        BufferedImage source = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = source.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, 100, 100);
        graphics.dispose();

        Detection detection = new Detection(
                new BoundingBox(10, 10, 60, 60), "person", 0, 0.9f);

        BufferedImage output = DetectionOverlay.draw(source, List.of(detection));

        assertEquals(source.getRGB(0, 0), output.getRGB(0, 0));
        assertNotEquals(source.getRGB(10, 10), output.getRGB(10, 10));
    }
}
