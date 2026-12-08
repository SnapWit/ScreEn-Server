package com.snapwit.server.image;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageServiceTest {
    @Test
    void 큰_이미지는_가로_1080으로_줄인다() throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2160, 1000, BufferedImage.TYPE_INT_RGB), "png", out);
        BufferedImage small = ImageService.shrink(out.toByteArray());
        assertEquals(1080, small.getWidth());
        assertEquals(500, small.getHeight());
    }

    @Test
    void 허용한_곳의_https_주소만_받는다() {
        assertTrue(ImageService.allowed(URI.create("https://upload.wikimedia.org/a.jpg")));
        assertFalse(ImageService.allowed(URI.create("http://upload.wikimedia.org/a.jpg")));
        assertFalse(ImageService.allowed(URI.create("https://localhost/a.jpg")));
        assertFalse(ImageService.allowed(URI.create("https://upload.wikimedia.org.evil.test/a.jpg")));
    }
}
