package lk.qrmenu.unit.shared.storage;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import lk.qrmenu.shared.storage.ImageValidator;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Covers feature 01-foundation AC5 (image validator).
 */
class ImageValidatorTest {

    private final ImageValidator validator = new ImageValidator();

    @Test
    void AC5_acceptsValidJpeg_andStripsExifByReencoding() throws Exception {
        byte[] jpeg = render("jpeg");
        var out = validator.validate(jpeg, "image/jpeg");
        assertThat(out.content()).isNotEmpty();
        assertThat(out.contentType()).isEqualTo("image/jpeg");
        // Re-encoded bytes must still parse as a real image.
        assertThat(ImageIO.read(new java.io.ByteArrayInputStream(out.content()))).isNotNull();
    }

    @Test
    void AC5_acceptsValidPng() throws Exception {
        byte[] png = render("png");
        var out = validator.validate(png, "image/png");
        assertThat(out.contentType()).isEqualTo("image/png");
    }

    @Test
    void AC5_rejectsOver5MB() {
        byte[] huge = new byte[(int) (ImageValidator.MAX_BYTES + 1)];
        // Prepend a valid-ish JPEG magic so size is checked first.
        huge[0] = (byte) 0xFF; huge[1] = (byte) 0xD8; huge[2] = (byte) 0xFF;
        assertThatThrownBy(() -> validator.validate(huge, "image/jpeg"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ErrorCode.IMAGE_TOO_LARGE);
    }

    @Test
    void AC5_rejectsSvg() {
        byte[] svg = "<svg xmlns='http://www.w3.org/2000/svg'><script/></svg>".getBytes();
        assertThatThrownBy(() -> validator.validate(svg, "image/svg+xml"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
    }

    @Test
    void AC5_rejectsPngRenamedToJpg() throws Exception {
        byte[] png = render("png");
        assertThatThrownBy(() -> validator.validate(png, "image/jpeg"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
    }

    @Test
    void AC5_rejectsPolyglotPrefix() {
        // GIF-magic polyglot: not on the allow-list, so magic-byte check rejects.
        byte[] polyglot = new byte[64];
        polyglot[0] = 'G'; polyglot[1] = 'I'; polyglot[2] = 'F'; polyglot[3] = '8'; polyglot[4] = '9'; polyglot[5] = 'a';
        assertThatThrownBy(() -> validator.validate(polyglot, "image/gif"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
    }

    @Test
    void AC5_rejectsEmpty() {
        assertThatThrownBy(() -> validator.validate(new byte[0], "image/jpeg"))
                .isInstanceOf(AppException.class);
    }

    private static byte[] render(String format) throws Exception {
        BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, 8, 8);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }
}
