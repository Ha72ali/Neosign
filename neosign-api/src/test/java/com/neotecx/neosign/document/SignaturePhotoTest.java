package com.neotecx.neosign.document;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Base64;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class SignaturePhotoTest {
    private String photo(String type, int size, int width, int height) throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), type, output);
        return "data:image/" + type + ";base64," + Base64.getEncoder()
            .encodeToString(Arrays.copyOf(output.toByteArray(), size));
    }

    @Test void acceptsInclusiveLimits() throws Exception {
        assertEquals(400, SignaturePhoto.read(photo("png", 102400, 400, 100)).getWidth());
        assertEquals(100, SignaturePhoto.read(photo("jpeg", 524288, 400, 100)).getHeight());
    }

    @Test void rejectsOutOfRangeFiles() {
        for (int size : new int[]{102399,524289}) {
            assertThrows(ResponseStatusException.class, () -> SignaturePhoto.read(photo("png", size, 400, 100)));
        }
    }

    @Test void rejectsInvalidOrMislabeledDataAndLargeDimensions() throws Exception {
        String image = photo("png", 120000, 400, 100);
        for (String value : new String[]{"data:image/png;base64,???", image.replace("png","jpeg"),
                "data:image/png;base64," + "A".repeat(160000), photo("png", 120000, 2200, 2200)}) {
            assertThrows(ResponseStatusException.class, () -> SignaturePhoto.read(value));
        }
    }
}
