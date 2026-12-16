package com.example.directory.member;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PhotoProcessorTest {

    private final PhotoProcessor processor = new PhotoProcessor();

    @Test
    void cropsToCenteredSquareAndShrinks() throws Exception {
        BufferedImage wide = new BufferedImage(1200, 600, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = wide.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 300, 600);     // left edge — should be cropped away
        g.setColor(Color.GREEN);
        g.fillRect(300, 0, 600, 600);   // center square
        g.setColor(Color.BLUE);
        g.fillRect(900, 0, 300, 600);   // right edge — cropped away
        g.dispose();

        BufferedImage out = decode(processor.toSquareJpeg(encode(wide, "png")));
        assertThat(out.getWidth()).isEqualTo(400);
        assertThat(out.getHeight()).isEqualTo(400);
        assertThat(dominant(out.getRGB(5, 200))).isEqualTo('G');
        assertThat(dominant(out.getRGB(395, 200))).isEqualTo('G');
    }

    @Test
    void phonePhotoTakenSidewaysIsTurnedUpright() throws Exception {
        // Top half red, bottom half blue, with EXIF orientation 6 ("rotate 90° clockwise to view").
        BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 200, 100);
        g.setColor(Color.BLUE);
        g.fillRect(0, 100, 200, 100);
        g.dispose();
        byte[] jpeg = withExifOrientation(encode(img, "jpeg"), 6);
        assertThat(PhotoProcessor.ExifOrientation.read(jpeg)).isEqualTo(6);

        BufferedImage out = decode(processor.toSquareJpeg(jpeg));
        // After rotating clockwise, the old top (red) is on the right and the old bottom (blue) on the left.
        assertThat(dominant(out.getRGB(190, 100))).isEqualTo('R');
        assertThat(dominant(out.getRGB(10, 100))).isEqualTo('B');
    }

    @Test
    void rejectsFilesThatAreNotImages() {
        assertThatThrownBy(() -> processor.toSquareJpeg("hello".getBytes()))
                .isInstanceOf(MemberException.class);
    }

    private static byte[] withExifOrientation(byte[] jpeg, int orientation) {
        byte[] app1 = {
                (byte) 0xFF, (byte) 0xE1, 0, 34,                // APP1 marker, length 34
                'E', 'x', 'i', 'f', 0, 0,                       // "Exif\0\0"
                'M', 'M', 0, 42, 0, 0, 0, 8,                    // big-endian TIFF header, IFD at offset 8
                0, 1,                                           // 1 entry
                0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0, // Orientation (SHORT)
                0, 0, 0, 0                                      // no next IFD
        };
        byte[] out = new byte[jpeg.length + app1.length];
        System.arraycopy(jpeg, 0, out, 0, 2);                   // SOI
        System.arraycopy(app1, 0, out, 2, app1.length);
        System.arraycopy(jpeg, 2, out, 2 + app1.length, jpeg.length - 2);
        return out;
    }

    private static char dominant(int rgb) {
        int r = (rgb >> 16) & 0xFF, gr = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        return r > gr && r > b ? 'R' : gr > b ? 'G' : 'B';
    }

    private static byte[] encode(BufferedImage img, String format) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }

    private static BufferedImage decode(byte[] bytes) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(bytes));
    }
}
