package io.github.imnotstrad.objectdetection;

import nu.pattern.OpenCV;
import org.opencv.core.Mat;
import org.opencv.imgproc.Imgproc;
import org.opencv.videoio.VideoCapture;
import org.opencv.videoio.Videoio;

import java.awt.image.BufferedImage;

/** Thin OpenCV webcam wrapper that returns frames as BufferedImages. */
final class Webcam implements AutoCloseable {

    static {
        OpenCV.loadLocally();
    }

    private final VideoCapture capture;
    private final Mat frame = new Mat();

    Webcam(int index) {
        capture = new VideoCapture(index);
        if (!capture.isOpened()) {
            capture.release();
            throw new IllegalStateException("No camera found at index " + index);
        }
        capture.set(Videoio.CAP_PROP_FRAME_WIDTH, 640);
        capture.set(Videoio.CAP_PROP_FRAME_HEIGHT, 480);
    }

    BufferedImage read() {
        if (!capture.read(frame) || frame.empty()) {
            return null;
        }
        return toBufferedImage(frame);
    }

    static BufferedImage toBufferedImage(Mat mat) {
        if (mat.channels() == 4) {
            Imgproc.cvtColor(mat, mat, Imgproc.COLOR_BGRA2BGR);
        }
        if (mat.channels() == 3) {
            // setDataElements wants band order R,G,B, but OpenCV hands us BGR.
            Imgproc.cvtColor(mat, mat, Imgproc.COLOR_BGR2RGB);
        }

        int channels = mat.channels();
        int width = mat.cols();
        int height = mat.rows();
        int type = channels == 1 ? BufferedImage.TYPE_BYTE_GRAY : BufferedImage.TYPE_3BYTE_BGR;

        byte[] pixels = new byte[width * height * channels];
        mat.get(0, 0, pixels);

        BufferedImage image = new BufferedImage(width, height, type);
        image.getRaster().setDataElements(0, 0, width, height, pixels);
        return image;
    }

    @Override
    public void close() {
        capture.release();
        frame.release();
    }
}
