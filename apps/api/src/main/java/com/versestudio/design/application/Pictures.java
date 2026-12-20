package com.versestudio.design.application;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Decoding, measuring and shrinking generated pictures before they're kept. */
final class Pictures {

    /** Kept pictures are JPEGs no larger than this on their long side. */
    static final int MAX_SIDE = 1920;
    static final float QUALITY = 0.85f;
    /** Used when the picture can't be decoded: mid grey asks for a strong scrim. */
    static final String UNKNOWN_AVERAGE = "#808080";

    record Kept(byte[] bytes, String mimeType, String averageColor) {
    }

    private Pictures() {
    }

    /**
     * Uploads larger than this many pixels aren't decoded: a small file can claim a huge image,
     * and decoding takes 4 bytes a pixel. The browser sends at most 1920 px on the long side.
     */
    static final long MAX_PIXELS = 4096L * 4096L;

    /**
     * The writer's own photo, always re-encoded as a JPEG at most {@link #MAX_SIDE} on its long
     * side, which also drops its metadata (camera, place). Null if it isn't a picture this can read.
     */
    static Kept upload(byte[] bytes) {
        BufferedImage image;
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            if (readers == null || !readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
                    return null;
                }
                image = reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException ex) {
            return null;
        }
        if (image == null || image.getWidth() < 1 || image.getHeight() < 1) {
            return null;
        }
        int longSide = Math.max(image.getWidth(), image.getHeight());
        return new Kept(jpeg(scaled(image, Math.min(1.0, (double) MAX_SIDE / longSide))), "image/jpeg",
                averageOfMiddle(image));
    }

    /** A JPEG of the picture, at most {@link #MAX_SIDE} wide or tall, with its average colour. */
    static Kept prepare(byte[] bytes, String mimeType) {
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException ex) {
            image = null;
        }
        if (image == null) {
            return new Kept(bytes, mimeType, UNKNOWN_AVERAGE);
        }
        String average = averageOfMiddle(image);
        int longSide = Math.max(image.getWidth(), image.getHeight());
        boolean jpeg = "image/jpeg".equals(mimeType);
        if (jpeg && longSide <= MAX_SIDE) {
            return new Kept(bytes, mimeType, average);
        }
        return new Kept(jpeg(scaled(image, Math.min(1.0, (double) MAX_SIDE / longSide))), "image/jpeg", average);
    }

    /** The average colour of the middle of the picture, where the text sits. */
    static String averageOfMiddle(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        int x0 = w / 5;
        int y0 = h / 5;
        int x1 = w - x0;
        int y1 = h - y0;
        int stepX = Math.max(1, (x1 - x0) / 60);
        int stepY = Math.max(1, (y1 - y0) / 60);
        long r = 0;
        long g = 0;
        long b = 0;
        long n = 0;
        for (int y = y0; y < y1; y += stepY) {
            for (int x = x0; x < x1; x += stepX) {
                int rgb = image.getRGB(x, y);
                r += (rgb >> 16) & 255;
                g += (rgb >> 8) & 255;
                b += rgb & 255;
                n++;
            }
        }
        if (n == 0) {
            return UNKNOWN_AVERAGE;
        }
        return String.format(Locale.ROOT, "#%02x%02x%02x", r / n, g / n, b / n);
    }

    private static BufferedImage scaled(BufferedImage image, double factor) {
        int w = Math.max(1, (int) Math.round(image.getWidth() * factor));
        int h = Math.max(1, (int) Math.round(image.getHeight() * factor));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(image, 0, 0, w, h, java.awt.Color.WHITE, null);
        g.dispose();
        return out;
    }

    private static byte[] jpeg(BufferedImage image) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(QUALITY);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException ex) {
            throw new IllegalStateException("couldn't encode the picture", ex);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
