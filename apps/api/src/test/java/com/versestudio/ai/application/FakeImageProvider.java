package com.versestudio.ai.application;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/** A scripted image model for tests: paints a flat picture in the colour asked for. */
public class FakeImageProvider implements ImageProvider {

    public record Received(String prompt, String aspectRatio) {
    }

    private final List<Received> received = new ArrayList<>();
    private Color color = new Color(20, 30, 60);
    private boolean fail;
    private Runnable whilePainting = () -> { };
    private RuntimeException refusal;

    /** Refuses the next paintings the way a free-tier key is refused. */
    public synchronized FakeImageProvider refuse(RuntimeException error) {
        this.refusal = error;
        return this;
    }

    /** Runs during the next paintings, e.g. to change the design meanwhile. */
    public synchronized FakeImageProvider whilePainting(Runnable action) {
        this.whilePainting = action;
        return this;
    }

    public synchronized FakeImageProvider paint(Color newColor) {
        this.color = newColor;
        return this;
    }

    public synchronized FakeImageProvider fail() {
        this.fail = true;
        return this;
    }

    public synchronized void reset() {
        received.clear();
        color = new Color(20, 30, 60);
        fail = false;
        whilePainting = () -> { };
        refusal = null;
    }

    public synchronized List<Received> received() {
        return List.copyOf(received);
    }

    @Override
    public synchronized GeneratedImage generate(String prompt, String aspectRatio) {
        received.add(new Received(prompt, aspectRatio));
        whilePainting.run();
        if (refusal != null) {
            throw refusal;
        }
        if (fail) {
            throw new AiUnavailableException("scripted image failure", null);
        }
        BufferedImage image = new BufferedImage(40, 50, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, 40, 50);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return new GeneratedImage(out.toByteArray(), "image/png");
    }

    @Override
    public String model() {
        return "fake-image-model";
    }

    @Override
    public BigDecimal pricePerImageUsd() {
        return new BigDecimal("0.04");
    }
}
