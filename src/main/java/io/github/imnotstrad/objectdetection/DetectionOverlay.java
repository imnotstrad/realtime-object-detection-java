package io.github.imnotstrad.objectdetection;

import io.github.inference4j.vision.BoundingBox;
import io.github.inference4j.vision.Detection;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** Draws detection boxes and labels on a copy of the frame. */
public final class DetectionOverlay {

    private static final Color LABEL_BACKGROUND = new Color(0, 0, 0, 180);

    private DetectionOverlay() {
    }

    public static BufferedImage draw(BufferedImage source, List<Detection> detections) {
        BufferedImage output = new BufferedImage(
                source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = output.createGraphics();
        try {
            g.drawImage(source, 0, 0, null);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));

            List<Rectangle> usedLabels = new ArrayList<>();
            for (Detection detection : detections) {
                drawDetection(g, detection, output.getWidth(), output.getHeight(), usedLabels);
            }
        } finally {
            g.dispose();
        }
        return output;
    }

    private static void drawDetection(Graphics2D g, Detection detection, int imageWidth, int imageHeight,
                                      List<Rectangle> usedLabels) {
        BoundingBox box = detection.box();
        int x = clamp(Math.round(box.x1()), 0, imageWidth - 1);
        int y = clamp(Math.round(box.y1()), 0, imageHeight - 1);
        int width = clamp(Math.round(box.width()), 1, imageWidth - x);
        int height = clamp(Math.round(box.height()), 1, imageHeight - y);

        Color color = Color.getHSBColor((detection.classIndex() * 0.61803398875f) % 1f, 0.75f, 1f);
        g.setColor(color);
        g.setStroke(new BasicStroke(3f));
        g.drawRect(x, y, width, height);

        String label = String.format("%s %.0f%%", detection.label(), detection.confidence() * 100);
        FontMetrics metrics = g.getFontMetrics();
        int labelWidth = metrics.stringWidth(label) + 8;
        int labelHeight = metrics.getHeight() + 2;
        int labelY = y >= labelHeight ? y - labelHeight : y;

        Rectangle labelBounds = new Rectangle(x, labelY, labelWidth, labelHeight);
        for (int attempt = 0; attempt < 20 && overlapsAny(labelBounds, usedLabels); attempt++) {
            labelBounds.y += labelHeight + 2;
            if (labelBounds.y + labelHeight > imageHeight) {
                labelBounds.y = Math.max(0, y);
                break;
            }
        }
        usedLabels.add(labelBounds);

        g.setColor(LABEL_BACKGROUND);
        g.fillRect(labelBounds.x, labelBounds.y, labelBounds.width, labelBounds.height);
        g.setColor(Color.WHITE);
        g.drawString(label, labelBounds.x + 4, labelBounds.y + metrics.getAscent() + 1);
    }

    private static boolean overlapsAny(Rectangle bounds, List<Rectangle> usedLabels) {
        for (Rectangle used : usedLabels) {
            if (bounds.intersects(used)) {
                return true;
            }
        }
        return false;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }
}
