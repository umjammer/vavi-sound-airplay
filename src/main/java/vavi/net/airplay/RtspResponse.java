/*
 * https://github.com/bencall/RPlay
 */

package vavi.net.airplay;


/**
 * @author bencall
 */
public class RtspResponse {

    private final StringBuilder response = new StringBuilder();

    private String content = "";

    public RtspResponse(String firstLine) {
        response.append(firstLine).append("\r\n");
    }

    public void addHeader(String key, String value) {
        response.append(key).append(": ").append(value).append("\r\n");
    }

    /**
     * Gives the response a body. Only textual bodies are needed, senders ask us for the volume
     * and nothing else.
     */
    public void setContent(String contentType, String content) {
        this.content = content;
        addHeader("Content-Type", contentType);
        addHeader("Content-Length", String.valueOf(content.length()));
    }

    /**
     * close the response
     */
    public void flush() {
        response.append("\r\n").append(content);
    }

    @Override
    public String toString() {
        return response.toString();
    }

    public String toDebugString() {
        return " -> " + response.toString().replaceAll("\r\n", "\r\n -> ");
    }
}
