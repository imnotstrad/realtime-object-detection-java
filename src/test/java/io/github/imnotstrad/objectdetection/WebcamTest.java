package io.github.imnotstrad.objectdetection;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Scalar;

import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WebcamTest {

    @BeforeAll
    static void loadOpenCv() {
        nu.pattern.OpenCV.loadLocally();
    }

    @Test
    void keepsRedRedWhenConvertingBgrFrame() {
        // OpenCV Scalar is B,G,R: this Mat is pure red.
        Mat red = new Mat(2, 2, CvType.CV_8UC3, new Scalar(0, 0, 255));
        try {
            BufferedImage image = Webcam.toBufferedImage(red);
            assertEquals(0xFF0000, image.getRGB(0, 0) & 0xFFFFFF, "red must not become blue");
        } finally {
            red.release();
        }
    }
}
