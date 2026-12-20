package com.aaharya.platformservice;

import com.luciad.imageio.webp.CompressionType;
import com.luciad.imageio.webp.WebPWriteParam;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.stereotype.Component;

@Component
final class WebpImageOptimizer {
    private static final int MAX_DIMENSION = 2000;
    private static final long MAX_INPUT_PIXELS = 268_402_689L;
    private static final float QUALITY = 0.80f;

    byte[] optimize(byte[] source) throws IOException {
        BufferedImage input;
        try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(source))) {
            if (stream == null) throw new IOException("Unable to read image payload");
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IOException("Unsupported image payload");
            var reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > MAX_INPUT_PIXELS)
                    throw new IOException("Image dimensions exceed the supported limit");
                input = reader.read(0);
            } finally {
                reader.dispose();
            }
        }
        if (input == null) throw new IOException("Unable to decode image payload");

        BufferedImage image = resizeInside(input, MAX_DIMENSION, MAX_DIMENSION);
        ImageWriter writer = ImageIO.getImageWritersByMIMEType("image/webp").hasNext()
            ? ImageIO.getImageWritersByMIMEType("image/webp").next() : null;
        if (writer == null) throw new IOException("WebP encoder is unavailable");
        try (var bytes = new ByteArrayOutputStream(); var output = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(output);
            WebPWriteParam parameters = (WebPWriteParam) writer.getDefaultWriteParam();
            parameters.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            parameters.setCompressionType(CompressionType.Lossy);
            parameters.setCompressionQuality(QUALITY);
            writer.write(null, new IIOImage(image, null, null), parameters);
            output.flush();
            return bytes.toByteArray();
        } finally {
            writer.dispose();
            if (image != input) image.flush();
            input.flush();
        }
    }

    private BufferedImage resizeInside(BufferedImage source, int maxWidth, int maxHeight) {
        double ratio = Math.min(1.0, Math.min((double) maxWidth / source.getWidth(), (double) maxHeight / source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * ratio));
        int height = Math.max(1, (int) Math.round(source.getHeight() * ratio));
        if (width == source.getWidth() && height == source.getHeight()) return source;

        int type = source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage resized = new BufferedImage(width, height, type);
        Graphics2D graphics = resized.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return resized;
    }
}
