package lk.qrmenu.shared.storage;

import lk.qrmenu.shared.exception.AppException;
import lk.qrmenu.shared.exception.ErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Set;

/**
 * Validates and re-encodes uploaded images (CLAUDE.md rule 9, AC5):
 *  - max 5 MB
 *  - allow-list: jpeg, png, webp (checked via magic bytes, not just Content-Type)
 *  - rejects: SVG, polyglots, mismatched content-type
 *  - re-encodes via ImageIO → drops EXIF (and most polyglot vectors)
 *
 * NB: WEBP detection is magic-byte only; re-encoding WEBP to WEBP requires the TwelveMonkeys
 * WEBP plugin which we'll add in Phase 3 when menu image upload lands. For now WEBP input is
 * accepted magic-byte-wise but re-encoded as PNG by default — safer for MVP. Flagged for QA.
 */
@Component
public class ImageValidator {

    public static final long MAX_BYTES = 5 * 1024 * 1024L;
    private static final Set<String> ALLOWED = Set.of("image/jpeg", "image/png", "image/webp");

    public ValidatedImage validate(byte[] input, String declaredContentType) {
        if (input == null || input.length == 0) {
            throw new AppException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED, HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Empty upload");
        }
        if (input.length > MAX_BYTES) {
            throw new AppException(ErrorCode.IMAGE_TOO_LARGE, HttpStatus.PAYLOAD_TOO_LARGE,
                    "Image exceeds 5 MB limit");
        }
        String sniffed = sniff(input);
        if (sniffed == null) {
            throw new AppException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED, HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Unsupported or unrecognised image format");
        }
        if (!ALLOWED.contains(sniffed)) {
            throw new AppException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED, HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Rejected image type: " + sniffed);
        }
        if (declaredContentType != null && !declaredContentType.isBlank()
                && !declaredContentType.equalsIgnoreCase(sniffed)) {
            throw new AppException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED, HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Declared content-type " + declaredContentType + " does not match file magic " + sniffed);
        }

        // Re-encode: this drops EXIF and defuses most polyglot tricks (the file must decode
        // as a pure image, and we write out ONLY the pixel data).
        byte[] reencoded;
        String outContentType;
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(input));
            if (img == null) {
                throw new AppException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED, HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                        "Image could not be decoded");
            }
            if ("image/jpeg".equals(sniffed)) {
                outContentType = "image/jpeg";
                reencoded = encode(img, "jpeg", 0.9f);
            } else {
                // png and (for now) webp are both written as PNG — lossless, strips EXIF.
                outContentType = "image/png";
                reencoded = encode(img, "png", 1f);
            }
        } catch (IOException e) {
            throw new AppException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED, HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Failed to decode image", e);
        }
        return new ValidatedImage(reencoded, outContentType, sniffed);
    }

    private static byte[] encode(BufferedImage img, String format, float quality) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageWriter writer = ImageIO.getImageWritersByFormatName(format).next();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if ("jpeg".equals(format) && param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(quality);
            }
            writer.write(null, new IIOImage(img, null, null), param);
        } finally {
            writer.dispose();
        }
        return baos.toByteArray();
    }

    /** Returns the sniffed MIME or {@code null} if unrecognised. */
    public static String sniff(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 && (b[2] & 0xff) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 8
                && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && (b[4] & 0xff) == 0x0D && (b[5] & 0xff) == 0x0A && (b[6] & 0xff) == 0x1A && (b[7] & 0xff) == 0x0A) {
            return "image/png";
        }
        if (b.length >= 12
                && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    public record ValidatedImage(byte[] content, String contentType, String originalSniffedType) {}
}
