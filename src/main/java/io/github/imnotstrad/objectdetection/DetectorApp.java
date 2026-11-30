package io.github.imnotstrad.objectdetection;

import io.github.inference4j.model.LocalModelSource;
import io.github.inference4j.preprocessing.image.Labels;
import io.github.inference4j.vision.Detection;
import io.github.inference4j.vision.ObjectDetector;
import io.github.inference4j.vision.RtDetrDetector;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Image;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Swing MVP: webcam or image in, annotated detections out. */
public final class DetectorApp extends JFrame {

    private static final float CONFIDENCE = 0.5f;
    private static final int CAMERA_INDEX = 0;

    private final ObjectDetector detector;
    private final ProductMatcher products;
    private final JLabel canvas = new JLabel("Ready. Start the camera or open an image.", SwingConstants.CENTER);
    private final JLabel status = new JLabel(" Ready");
    private final JButton cameraButton = new JButton("Start camera");
    private final JButton stopButton = new JButton("Stop camera");
    private final JButton imageButton = new JButton("Open image");
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "detector");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicReference<RenderedFrame> latest = new AtomicReference<>();
    private final Timer painter;
    private volatile Webcam webcam;

    public DetectorApp() {
        super("Java Real-Time Object Detection");
        detector = createDetector();
        products = ProductMatcher.load(Path.of("refs"));
        buildUi();

        painter = new Timer(33, event -> {
            RenderedFrame frame = latest.getAndSet(null);
            if (frame != null) {
                showFrame(frame.image());
                status.setText(" " + frame.status());
            }
        });
        painter.start();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                new DetectorApp().setVisible(true);
            } catch (Throwable error) {
                showFatal(error);
            }
        });
    }

    private static ObjectDetector createDetector() {
        Path modelRoot = Path.of("models");
        Path modelFile = modelRoot.resolve("dfine-nano/model.onnx");
        Path labelsFile = modelRoot.resolve("dfine-nano/labels.txt");

        if (!Files.isRegularFile(modelFile)) {
            throw new IllegalStateException(
                    "Model file not found: " + modelFile.toAbsolutePath()
                            + "\nSee README.md for the expected models/dfine-nano/ layout.");
        }

        return RtDetrDetector.builder()
                .modelId("dfine-nano")
                .modelSource(new LocalModelSource(modelRoot))
                .labels(Labels.fromFile(labelsFile))
                .confidenceThreshold(CONFIDENCE)
                .build();
    }

    private void buildUi() {
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                shutdown();
            }
        });

        canvas.setPreferredSize(new Dimension(800, 600));
        canvas.setOpaque(true);
        canvas.setBackground(java.awt.Color.BLACK);
        canvas.setForeground(java.awt.Color.WHITE);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        controls.add(cameraButton);
        controls.add(stopButton);
        controls.add(imageButton);

        JPanel footer = new JPanel(new BorderLayout());
        footer.add(status, BorderLayout.WEST);

        cameraButton.addActionListener(event -> startCamera());
        stopButton.addActionListener(event -> stopCamera());
        imageButton.addActionListener(event -> openImage());
        stopButton.setEnabled(false);

        add(controls, BorderLayout.NORTH);
        add(canvas, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);

        pack();
        setLocationRelativeTo(null);
    }

    private void startCamera() {
        if (running.get()) {
            return;
        }

        running.set(true);
        cameraButton.setEnabled(false);
        stopButton.setEnabled(true);
        status.setText(" Opening camera...");

        worker.submit(() -> {
            Webcam camera = null;
            try {
                camera = new Webcam(CAMERA_INDEX);
                if (!running.get()) {
                    return;
                }
                webcam = camera;

                int errors = 0;
                int frames = 0;
                double fps = 0;
                long fpsStart = System.nanoTime();

                while (running.get()) {
                    try {
                        BufferedImage image = camera.read();
                        if (image == null) {
                            Thread.sleep(10);
                            continue;
                        }

                        List<Detection> detections = products.relabel(
                                image, detector.detect(image, CONFIDENCE, 0f));
                        BufferedImage annotated = DetectionOverlay.draw(image, detections);
                        errors = 0;
                        frames++;

                        long now = System.nanoTime();
                        if (now - fpsStart >= 1_000_000_000L) {
                            fps = frames * 1_000_000_000.0 / (now - fpsStart);
                            frames = 0;
                            fpsStart = now;
                        }

                        latest.set(new RenderedFrame(annotated,
                                String.format("Camera %d  •  %.1f FPS  •  %d objects",
                                        CAMERA_INDEX, fps, detections.size())));
                    } catch (RuntimeException error) {
                        if (++errors >= 10) {
                            throw error;
                        }
                        Thread.sleep(10);
                    }
                }
            } catch (Throwable error) {
                SwingUtilities.invokeLater(() -> {
                    status.setText(" Camera unavailable — use Open image");
                    showError("Webcam unavailable",
                            "Could not use the webcam.\n\n" + error.getMessage()
                                    + "\n\nUse Open image instead.");
                });
            } finally {
                running.set(false);
                webcam = null;
                if (camera != null) {
                    camera.close();
                }
                SwingUtilities.invokeLater(() -> {
                    cameraButton.setEnabled(true);
                    stopButton.setEnabled(false);
                });
            }
        });
    }

    private void stopCamera() {
        running.set(false);
        cameraButton.setEnabled(true);
        stopButton.setEnabled(false);
        status.setText(" Camera stopped");
    }

    private void openImage() {
        stopCamera();

        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Open an image");
        chooser.setFileFilter(new FileNameExtensionFilter("Images", "jpg", "jpeg", "png", "bmp"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }

        File file = chooser.getSelectedFile();
        status.setText(" Detecting " + file.getName() + "...");

        worker.submit(() -> {
            try {
                BufferedImage image = ImageIO.read(file);
                if (image == null) {
                    throw new IllegalArgumentException("Unsupported image format");
                }

                List<Detection> detections = products.relabel(
                        image, detector.detect(image, CONFIDENCE, 0f));
                BufferedImage annotated = DetectionOverlay.draw(image, detections);
                latest.set(new RenderedFrame(annotated,
                        String.format("%s  •  %d objects", file.getName(), detections.size())));
            } catch (Throwable error) {
                SwingUtilities.invokeLater(() -> {
                    status.setText(" Image failed");
                    showError("Could not read image",
                            "The image could not be processed.\n\n" + error.getMessage());
                });
            }
        });
    }

    private void showFrame(BufferedImage image) {
        int maxWidth = Math.max(canvas.getWidth(), 800);
        int maxHeight = Math.max(canvas.getHeight(), 600);
        double scale = Math.min(1.0, Math.min(
                (double) maxWidth / image.getWidth(),
                (double) maxHeight / image.getHeight()));
        int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight() * scale));

        Image scaled = image.getScaledInstance(width, height, Image.SCALE_SMOOTH);
        canvas.setText(null);
        canvas.setIcon(new ImageIcon(scaled));
    }

    private void shutdown() {
        // The painter timer keeps posting events; without stopping it the AWT
        // event queue never drains and the JVM stays alive after the window closes.
        painter.stop();
        running.set(false);
        worker.shutdownNow();
        try {
            worker.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }

        Webcam camera = webcam;
        if (camera != null) {
            camera.close();
        }
        products.close();
        detector.close();
        dispose();
    }

    private void showError(String title, String message) {
        JOptionPane.showMessageDialog(this, message, title, JOptionPane.ERROR_MESSAGE);
    }

    private static void showFatal(Throwable error) {
        error.printStackTrace();
        JOptionPane.showMessageDialog(null,
                "The app could not start.\n\n" + error.getMessage(),
                "Java Object Detection", JOptionPane.ERROR_MESSAGE);
        System.exit(1);
    }

    private record RenderedFrame(BufferedImage image, String status) {
    }
}
