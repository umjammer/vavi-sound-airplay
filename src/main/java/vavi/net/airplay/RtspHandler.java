/*
 * https://github.com/bencall/RPlay
 */

package vavi.net.airplay;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.lang.System.Logger.Level;
import java.lang.System.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.BadPaddingException;
import javax.crypto.IllegalBlockSizeException;
import javax.crypto.NoSuchPaddingException;

import vavi.net.airplay.RtspServer.RtspListener;
import vavi.net.airplay.RtspServer.RtspListener.RtspEvent;
import vavi.net.airplay.RtspServer.RtspListener.EventType;
import vavi.net.airplay.RtspServer.RtspListener.RequestType;
import vavi.util.ByteUtil;


/**
 * A primitive RTSP responder for replying iTunes
 *
 * @author bencall
 */
public class RtspHandler implements Runnable {

    private static final Logger logger = System.getLogger(RtspHandler.class.getName());

    private final List<RtspListener> listeners = new ArrayList<>();

    protected void fireUpdate(RtspEvent request) {
        listeners.forEach(l -> l.update(request));
    }

    public void addRtspListener(RtspListener listener) {
        listeners.add(listener);
    }

    private RaopSink.Buffer sink;

    public void setRaopSink(RaopSink.Buffer sink) {
        this.sink = sink;
//logger.log(Level.DEBUG, "rtsp sink set: " + sink + "@" + this.hashCode());
    }

    /** playback lead the sender may build up, in frames. 2 seconds at 44100 Hz */
    private static final int AUDIO_LATENCY = 88200;

    // Connected socket
    private final Socket socket;

    private int[] fmtp;
    // ANNOUNCE request infos
    private byte[] aesIv, aesKey;

    // Audio listener
    private RaopHandler raopHandler;
    /** the last volume the sender set, in dB */
    private double volume = -30;
    private final byte[] hwAddr;
    private final InputStream in;
    private final transient String password;
    private RtspResponse response;

    // Pre-define patterns
    private static final Pattern authPattern = Pattern
            .compile("Digest username=\"(.*)\", realm=\"(.*)\", nonce=\"(.*)\", uri=\"(.*)\", response=\"(.*)\"");
    private static final Pattern announcePattern = Pattern.compile("^a=([^:]+):(.+)", Pattern.MULTILINE);
    private static final Pattern controlPattern = Pattern.compile(";control_port=(\\d+)");
    private static final Pattern timingPattern = Pattern.compile(";timing_port=(\\d+)");
    private static final Pattern volumePattern = Pattern.compile("volume: (.+)");

    private final Crypto crypto;

    public RtspHandler(byte[] hwAddr, Socket socket) throws IOException {
        this(hwAddr, socket, null);
    }

    public RtspHandler(byte[] hwAddr, Socket socket, String password) throws IOException {
        this.hwAddr = hwAddr;
        this.socket = socket;
        this.password = password;
        in = new BufferedInputStream(socket.getInputStream());

        try {
            crypto = new Crypto();
        } catch (NoSuchAlgorithmException | NoSuchPaddingException e) {
            throw new IllegalStateException(e);
        }
    }

    public RtspResponse handleRequest(RtspRequest request) {

        if (password == null) {
            // No pass = ok!
            response = new RtspResponse("RTSP/1.0 200 OK");
            response.addHeader("Audio-Jack-Status", "connected; type=analog");
            response.addHeader("CSeq", request.getHeader("CSeq"));
        } else {
            // Default response (deny, deny, deny!)
            response = new RtspResponse("RTSP/1.0 401 UNAUTHORIZED");
            response.addHeader("WWW-Authenticate", "Digest realm=\"*\" nonce=\"*\"");
            response.addHeader("Method", "DENIED");

            String authRaw = request.getHeader("Authorization");

            // If supplied, check response
            if (authRaw != null) {
                Matcher auth = authPattern.matcher(authRaw);

                if (auth.find()) {
                    String username = auth.group(1);
                    String realm = auth.group(2);
                    String nonce = auth.group(3);
                    String uri = auth.group(4);
                    String resp = auth.group(5);
                    String method = request.getMethod();

                    String hash1 = md5Hash(username + ":" + realm + ":" + password).toUpperCase();
                    String hash2 = md5Hash(method + ":" + uri).toUpperCase();
                    String hash = md5Hash(hash1 + ":" + nonce + ":" + hash2).toUpperCase();

                    // Check against password
                    if (hash.equals(resp)) {
                        // Success!
                        response = new RtspResponse("RTSP/1.0 200 OK");
                        response.addHeader("Audio-Jack-Status", "connected; type=analog");
                        response.addHeader("CSeq", request.getHeader("CSeq"));
                    }
                }
            }
        }

        // Apple Challenge-Response field if needed
        String challenge = request.getHeader("Apple-Challenge");
        if (challenge != null) {

            // IP byte array
            // byte[] ip = socket.getLocalAddress().getAddress();
            SocketAddress localAddress = socket.getLocalSocketAddress(); // .getRemoteSocketAddress();

            byte[] ip = ((InetSocketAddress) localAddress).getAddress().getAddress();

logger.log(Level.DEBUG, "challenge: " + ByteUtil.toHexString(ip) + ", " + ByteUtil.toHexString(hwAddr));
            // Write
            response.addHeader("Apple-Response", getChallengeResponse(challenge, ip, hwAddr));
//        } else {
//logger.log(Level.INFO, "challenge is null");
        }

        RequestType method = requestType(request);
        if (method == null) {
            logger.log(Level.WARNING, "REQUEST(" + request.getMethod() + "): Not Supported Yet!");
            response.flush();
            return response;
        }

try {
        switch (method) {
        case OPTIONS:
            // The response field
            response.addHeader("Public", RequestType.list());
            break;
        case ANNOUNCE:
            // Nothing to do here. Juste get the keys and values
            Matcher m = announcePattern.matcher(text(request));
            while (m.find()) {
                if (m.group(1).contentEquals("fmtp")) {
                    // Parse FMTP as array
                    String[] temp = m.group(2).split(" ");
                    fmtp = new int[temp.length];
                    for (int i = 0; i < temp.length; i++) {
                        fmtp[i] = Integer.parseInt(temp[i]);
                    }

                } else if (m.group(1).contentEquals("rsaaeskey")) {
                    aesKey = this.decryptRSA(Base64.getDecoder().decode(m.group(2)));
                } else if (m.group(1).contentEquals("aesiv")) {
                    aesIv = Base64.getDecoder().decode(m.group(2));
                }
            }
            break;
        case SETUP:
            int controlPort = 0;
            int timingPort = 0;

            String value = request.getHeader("Transport");

            // Control port
            m = controlPattern.matcher(value);
            if (m.find()) {
                controlPort = Integer.parseInt(m.group(1));
            }

            // Timing port
            m = timingPattern.matcher(value);
            if (m.find()) {
                timingPort = Integer.parseInt(m.group(1));
            }

            // Launching audioserver
//logger.log(Level.DEBUG, "sink: " + sink + "@" + this.hashCode());
            raopHandler = new RaopHandler(new RaopPacket(aesIv, aesKey, fmtp, controlPort, timingPort),
                                          socket.getInetAddress(), sink);

            // the ports have to be ours. echoing the sender's own control and timing ports back
            // sends its sync packets and timing replies nowhere, and it gives up after a few seconds
            response.addHeader("Transport", "RTP/AVP/UDP;unicast;mode=record"
                    + ";server_port=" + raopHandler.getServerPort()
                    + ";control_port=" + raopHandler.getControlPort()
                    + ";timing_port=" + raopHandler.getTimingPort());

            // ??? Why ???
            response.addHeader("Session", "DEADBEEF");
            break;
        case RECORD:
            // Headers
            // Range: ntp=0-
            // RTP-Info: seq={Note 1};rtptime={Note 2}
            // Note 1: Initial value for the RTP Sequence Number, random 16 bit value
            // Note 2: Initial value for the RTP Timestamps, random 32 bit value

            // how far ahead of playback the sender may run, in frames. iTunes assumes 2 seconds
            response.addHeader("Audio-Latency", String.valueOf(AUDIO_LATENCY));
            break;
        case FLUSH:
            if (raopHandler != null) {
                raopHandler.flush();
            }
            break;
        case TEARDOWN:
            response.addHeader("Connection", "close");

            break;
        case SET_PARAMETER:
            // metadata and artwork also arrive here, with a binary body we have no use for
            m = volumePattern.matcher(text(request));
            if (m.find() && raopHandler != null) {
                volume = Double.parseDouble(m.group(1));
                raopHandler.setVolume(65536.0 * Math.pow(10.0, 0.05 * volume));
            }

            break;
        case GET_PARAMETER:
            // Music.app polls the volume to keep its own slider in sync
            if (text(request).contains("volume")) {
                response.setContent("text/parameters", "volume: " + volume + "\r\n");
            }
            break;
        default:
            logger.log(Level.WARNING, "REQUEST(" + method + "): Not Supported Yet!");
            logger.log(Level.WARNING, request.toString());
            break;
        }

        fireUpdate(new RtspEvent(this, method));

} catch (IllegalArgumentException e) {
 logger.log(Level.WARNING, e.getMessage());
}

        // We close the response
        response.flush();
        return response;
    }

    /**
     * The request the sender made, or null when it is not one we implement.
     * Recent Music.app also probes AirPlay 2 endpoints with POST and GET, which are not ours.
     */
    private static RequestType requestType(RtspRequest request) {
        String method = request.getMethod();
        if (method == null) {
            return null;
        }
        try {
            return RequestType.valueOf(method);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The request body as text, empty when it has none or it is binary. */
    private static String text(RtspRequest request) {
        String content = request.getContent();
        return content != null ? content : "";
    }

    /**
     * Generates md5 hash of a string.
     *
     * @param plaintext string
     * @return hash string
     */
    private static String md5Hash(String plaintext) {
        StringBuilder hashtext = new StringBuilder();

        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            md.update(plaintext.getBytes());
            byte[] digest = md.digest();

            BigInteger bigInt = new BigInteger(1, digest);
            hashtext = new StringBuilder(bigInt.toString(16));

            // Now we need to zero pad it if you actually want the full 32
            // chars.
            while (hashtext.length() < 32) {
                hashtext.insert(0, "0");
            }
        } catch (NoSuchAlgorithmException e) {
            logger.log(Level.ERROR, e.getMessage(), e);
        }

        return hashtext.toString();
    }

    /** */
    private String getChallengeResponse(String challenge, byte[] ip, byte[] hwAddr) {
        try {
            return crypto.getChallengeResponce(challenge, ip, hwAddr);
        } catch (InvalidKeyException | IllegalBlockSizeException | BadPaddingException e) {
logger.log(Level.ERROR, e.getMessage(), e);
            return null;
        }
    }

    /**
     * Decrypts with RSA priv key.
     *
     * @param array
     * @return null when description failure
     */
    private byte[] decryptRSA(byte[] array) {
        try {
            // Encrypt
            return crypto.decrypt(array);
        } catch (Exception e) {
            logger.log(Level.ERROR, e.getMessage(), e);
            return null;
        }
    }

    /**
     * Thread to listen packets
     */
    @Override
    public void run() {
        try {
            OutputStream out = socket.getOutputStream();

            while (true) {
logger.log(Level.DEBUG, "listening packets ... ");
                RtspRequest request = RtspRequest.read(in);
                if (request == null) {
                    break;
                }

                RtspResponse response = this.handleRequest(request);
if (logger.isLoggable(Level.DEBUG)) {
 System.out.println(request.toDebugString());
 System.out.println(response.toDebugString());
}
                // Write the response to the wire
                out.write(response.toString().getBytes(StandardCharsets.ISO_8859_1));
                out.flush();

                if ("TEARDOWN".equals(request.getMethod())) {
                    break;
                }
            }

        } catch (IOException e) {
            logger.log(Level.ERROR, e.getMessage(), e);
        } catch (Throwable t) {
            // this runs in an executor, an exception left to the future would be lost silently
            logger.log(Level.ERROR, t.getMessage(), t);
        } finally {
            try {
                socket.close();
            } catch (IOException e) {
                logger.log(Level.ERROR, e.getMessage(), e);
            }
            if (raopHandler != null) {
                raopHandler.stop();
            }
        }

        fireUpdate(new RtspEvent(this, EventType.CONNECTION_ENDED));
logger.log(Level.DEBUG, "connection ended.");
    }
}
