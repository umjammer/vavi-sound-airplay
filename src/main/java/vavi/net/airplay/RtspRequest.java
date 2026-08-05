/*
 * https://github.com/bencall/RPlay
 */

package vavi.net.airplay;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Extract information from RTSP Header
 *
 * @author bencall
 */
public class RtspRequest {

    /** end of the header block */
    private static final byte[] CRLFCRLF = {'\r', '\n', '\r', '\n'};

    /** Music.app sends album artwork of a few hundred kilobytes, so keep some room */
    private static final int MAX_CONTENT_LENGTH = 8 * 1024 * 1024;

    private String method;
    private String directory;
    private String rtspVersion;
    /** lower cased header name to value */
    private final Map<String, String> headers = new LinkedHashMap<>();
    private final String headerBlock;
    private byte[] body;

    private static final Pattern firstLinePattern = Pattern.compile("^(\\w+)\\s+(\\S+)\\s+RTSP/(\\S+)");
    private static final Pattern headerPattern = Pattern.compile("^([\\w-]+):[ \t]*(.*)$", Pattern.MULTILINE);

    /**
     * Reads one request off the wire.
     * <p>
     * The body is framed by {@code Content-Length} and kept as bytes. Music.app sends binary
     * bodies (artwork, DMAP metadata) whose length dwarfs any read buffer, so scanning the stream
     * for a blank line and decoding it as text loses the framing and desynchronizes the connection.
     *
     * @param in the socket input, must be buffered
     * @return null at end of stream
     */
    static RtspRequest read(InputStream in) throws IOException {
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        int matched = 0;
        while (matched < CRLFCRLF.length) {
            int c = in.read();
            if (c == -1) {
                if (header.size() == 0) {
                    return null;
                }
                throw new EOFException("truncated request header");
            }
            header.write(c);
            if (c == CRLFCRLF[matched]) {
                matched++;
            } else {
                // a stray '\r' still starts a new candidate match
                matched = c == CRLFCRLF[0] ? 1 : 0;
            }
        }

        // RTSP headers are ASCII, the body may be anything
        RtspRequest request = new RtspRequest(header.toString(StandardCharsets.ISO_8859_1));
        request.readBody(in);
        return request;
    }

    private void readBody(InputStream in) throws IOException {
        int length = contentLength();
        if (length <= 0) {
            return;
        }
        byte[] content = in.readNBytes(length);
        if (content.length != length) {
            throw new EOFException("truncated request body, expected " + length + " but got " + content.length);
        }
        body = content;
    }

    private int contentLength() {
        String value = getHeader("Content-Length");
        if (value == null) {
            return 0;
        }
        try {
            return Math.min(Integer.parseInt(value.trim()), MAX_CONTENT_LENGTH);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public RtspRequest(String headerBlock) {
        this.headerBlock = headerBlock;

        Matcher m = firstLinePattern.matcher(headerBlock);
        if (m.find()) {
            method = m.group(1);
            directory = m.group(2);
            rtspVersion = m.group(3);
        }

        m = headerPattern.matcher(headerBlock);
        while (m.find()) {
            headers.put(m.group(1).toLowerCase(Locale.ROOT), m.group(2).trim());
        }
    }

    @Override
    public String toString() {
        return headerBlock;
    }

    /**
     * The body as text, or null when there is none or it is not textual.
     */
    public String getContent() {
        if (body == null || !isTextual()) {
            return null;
        }
        String content = new String(body, StandardCharsets.UTF_8).trim();
        return content.isEmpty() ? null : content;
    }

    /** The raw body, or null when the request has none. */
    public byte[] getBody() {
        return body;
    }

    private boolean isTextual() {
        String type = getHeader("Content-Type");
        return type == null || type.startsWith("text/") || type.startsWith("application/sdp");
    }

    public String getMethod() {
        return method;
    }

    public String getVersion() {
        return rtspVersion;
    }

    public String getDirectory() {
        return directory;
    }

    public int getCode() {
        return 200;
    }

    public String getHeader(String headerName) {
        return headers.get(headerName.toLowerCase(Locale.ROOT));
    }

    public String toDebugString() {
        String content = getContent();
        String text = headerBlock + (content != null ? content
                : body != null ? "<" + body.length + " bytes of " + getHeader("Content-Type") + ">" : "");
        return " <- " + text.replaceAll("\r\n", "\r\n <- ");
    }
}
