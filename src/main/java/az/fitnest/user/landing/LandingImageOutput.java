package az.fitnest.user.landing;

import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Passes a stored picture on to the visitor. The type is read from the first bytes, because the stored one can be wrong,
 * and anything that is not a picture is refused: an uploaded web page must never open on our own address.
 */
public final class LandingImageOutput extends OutputStream {

    private final HttpServletResponse response;
    private boolean started;

    public LandingImageOutput(HttpServletResponse response) {
        this.response = response;
    }

    @Override
    public void write(byte[] bytes, int offset, int length) throws IOException {
        if (length == 0) {
            return;
        }
        if (!started) {
            String type = imageType(bytes, offset, length);
            if (type == null) {
                throw new IOException("Not a picture");
            }
            started = true;
            response.setContentType(type);
            // A new picture always gets a new number, so browsers may keep this one.
            response.setHeader("Cache-Control", "public, max-age=604800, immutable");
            response.setHeader("X-Content-Type-Options", "nosniff");
            // An SVG can carry scripts; this stops them when somebody opens the picture directly.
            response.setHeader("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; sandbox");
        }
        response.getOutputStream().write(bytes, offset, length);
    }

    @Override
    public void write(int value) throws IOException {
        write(new byte[]{(byte) value}, 0, 1);
    }

    public boolean isStarted() {
        return started;
    }

    static String imageType(byte[] bytes, int offset, int length) {
        String head = new String(bytes, offset, Math.min(length, 512), StandardCharsets.ISO_8859_1);
        if (head.startsWith("\u0089PNG")) {
            return "image/png";
        }
        if (head.startsWith("ÿØÿ")) {
            return "image/jpeg";
        }
        if (head.startsWith("GIF8")) {
            return "image/gif";
        }
        if (head.startsWith("RIFF") && head.startsWith("WEBP", 8)) {
            return "image/webp";
        }
        if (head.startsWith("ftypavif", 4)) {
            return "image/avif";
        }
        boolean svg = head.contains("<svg") && !head.toLowerCase(java.util.Locale.ROOT).contains("<html");
        return svg ? "image/svg+xml" : null;
    }
}
