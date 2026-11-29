package io.github.imnotstrad.objectdetection;

import io.github.inference4j.model.LocalModelSource;
import io.github.inference4j.preprocessing.image.Labels;
import io.github.inference4j.vision.Detection;
import io.github.inference4j.vision.ObjectDetector;
import io.github.inference4j.vision.RtDetrDetector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DetectorSmokeTest {

    @Test
    @Timeout(60)
    void detectsObjectsInTheSampleImage() throws Exception {
        Path modelRoot = Path.of("models");
        Path labelsFile = modelRoot.resolve("dfine-nano/labels.txt");
        Path sample = Path.of("samples/street.jpg");

        assertEquals(80, Labels.fromFile(labelsFile).size(), "COCO labels must be complete");

        try (ObjectDetector detector = RtDetrDetector.builder()
                .modelId("dfine-nano")
                .modelSource(new LocalModelSource(modelRoot))
                .labels(Labels.fromFile(labelsFile))
                .confidenceThreshold(0.3f)
                .build()) {

            List<Detection> detections = detector.detect(sample, 0.3f, 0f);

            assertFalse(detections.isEmpty(), "Expected at least one object in the sample image");
            assertTrue(detections.stream().allMatch(d -> d.confidence() > 0.3f));

            BufferedImage annotated = DetectionOverlay.draw(ImageIO.read(sample.toFile()), detections);
            Files.createDirectories(Path.of("target"));
            ImageIO.write(annotated, "jpg", Path.of("target/demo.jpg").toFile());
        }
    }
}
