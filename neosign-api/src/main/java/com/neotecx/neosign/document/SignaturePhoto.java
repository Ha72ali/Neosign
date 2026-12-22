package com.neotecx.neosign.document;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class SignaturePhoto {
    static final int MAX_BYTES = 512 * 1024;

    private static void require(boolean ok) {
        if (!ok) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "Use a valid PNG or JPEG signature between 100 and 512 KB, up to 4 megapixels.");
    }

    static BufferedImage read(String value) {
        String type = value.startsWith("data:image/png;base64,") ? "png" : "jpeg";
        String prefix = "data:image/" + type + ";base64,";
        require(value.startsWith(prefix) && value.length() <= prefix.length() + (MAX_BYTES + 2) / 3 * 4);
        try {
            byte[] bytes = Base64.getDecoder().decode(value.substring(prefix.length()));
            require(bytes.length >= 100 * 1024 && bytes.length <= MAX_BYTES);
            try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(input);
                require(readers.hasNext());
                var reader = readers.next();
                try {
                    require(reader.getFormatName().equalsIgnoreCase(type));
                    reader.setInput(input, true, true);
                    int w = reader.getWidth(0), h = reader.getHeight(0);
                    require(w > 0 && h > 0 && w <= 4096 && h <= 4096 && (long)w * h <= 4_000_000);
                    reader.addIIOReadWarningListener((source, warning) -> require(false));
                    return reader.read(0);
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid signature image");
        }
    }
}
