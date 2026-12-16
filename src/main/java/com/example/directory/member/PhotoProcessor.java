package com.example.directory.member;

import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Turns an uploaded photo (JPEG or PNG) into a small square JPEG: center-cropped,
 * at most 400x400, and turned upright using the phone camera's EXIF orientation.
 */
@Component
public class PhotoProcessor {

    static final int SIZE = 400;
    private static final long MAX_PIXELS = 60_000_000L; // refuse absurdly large images

    public byte[] toSquareJpeg(byte[] input) {
        BufferedImage source = read(input);
        int orientation = ExifOrientation.read(input);

        int side = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - side) / 2;
        int y = (source.getHeight() - side) / 2;
        int out = Math.min(SIZE, side);

        BufferedImage result = new BufferedImage(out, out, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = result.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(Color.WHITE); // background for transparent PNGs
            g.fillRect(0, 0, out, out);
            g.transform(orientationTransform(orientation, out));
            g.drawImage(source, 0, 0, out, out, x, y, x + side, y + side, null);
        } finally {
            g.dispose();
        }
        return writeJpeg(result);
    }

    private static BufferedImage read(byte[] input) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(input))) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            if (readers == null || !readers.hasNext()) {
                throw new MemberException("The photo must be a JPEG or PNG image.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
                    throw new MemberException("The photo is too large.");
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw new MemberException("The photo could not be read. Please use a JPEG or PNG image.");
        }
    }

    /** Maps the drawn square so that the result is upright, for EXIF orientations 1–8. */
    static AffineTransform orientationTransform(int orientation, int s) {
        // new AffineTransform(m00, m10, m01, m11, m02, m12):  x' = m00*x + m01*y + m02,  y' = m10*x + m11*y + m12
        return switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, s, 0);   // mirror horizontally
            case 3 -> new AffineTransform(-1, 0, 0, -1, s, s);  // rotate 180°
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, s);   // mirror vertically
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);    // transpose
            case 6 -> new AffineTransform(0, 1, -1, 0, s, 0);   // rotate 90° clockwise
            case 7 -> new AffineTransform(0, -1, -1, 0, s, s);  // transverse
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, s);   // rotate 90° counter-clockwise
            default -> new AffineTransform();
        };
    }

    private static byte[] writeJpeg(BufferedImage image) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.85f);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new IllegalStateException("Could not encode JPEG", e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    /** Minimal reader for the EXIF "Orientation" tag in a JPEG. Returns 1 (normal) when absent. */
    static final class ExifOrientation {

        static int read(byte[] b) {
            try {
                if (b.length < 4 || (b[0] & 0xFF) != 0xFF || (b[1] & 0xFF) != 0xD8) {
                    return 1; // not a JPEG
                }
                int pos = 2;
                while (pos + 4 <= b.length) {
                    if ((b[pos] & 0xFF) != 0xFF) {
                        return 1;
                    }
                    int marker = b[pos + 1] & 0xFF;
                    if (marker == 0xDA || marker == 0xD9) {
                        return 1; // image data starts; no EXIF found
                    }
                    int length = u16(b, pos + 2, false);
                    int data = pos + 4;
                    if (marker == 0xE1 && length >= 8 && data + 6 <= b.length
                            && b[data] == 'E' && b[data + 1] == 'x' && b[data + 2] == 'i' && b[data + 3] == 'f') {
                        return fromTiff(b, data + 6, Math.min(b.length, pos + 2 + length));
                    }
                    pos += 2 + length;
                }
            } catch (RuntimeException ignored) {
                // malformed EXIF — treat as upright
            }
            return 1;
        }

        private static int fromTiff(byte[] b, int tiff, int end) {
            boolean little = b[tiff] == 'I';
            int ifd = tiff + (int) u32(b, tiff + 4, little);
            int entries = u16(b, ifd, little);
            for (int i = 0; i < entries; i++) {
                int entry = ifd + 2 + i * 12;
                if (entry + 12 > end) {
                    break;
                }
                if (u16(b, entry, little) == 0x0112) {
                    int value = u16(b, entry + 8, little);
                    return value >= 1 && value <= 8 ? value : 1;
                }
            }
            return 1;
        }

        private static int u16(byte[] b, int i, boolean little) {
            int a = b[i] & 0xFF, c = b[i + 1] & 0xFF;
            return little ? (c << 8) | a : (a << 8) | c;
        }

        private static long u32(byte[] b, int i, boolean little) {
            long hi = u16(b, little ? i + 2 : i, little), lo = u16(b, little ? i : i + 2, little);
            return (hi << 16) | lo;
        }
    }
}
