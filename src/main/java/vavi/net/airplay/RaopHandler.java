/*
 * https://github.com/bencall/RPlay
 */

package vavi.net.airplay;

import java.io.IOException;
import java.lang.System.Logger.Level;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.lang.System.Logger;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import vavi.net.airplay.UdpServer.UdpHandler;


/**
 * Listens for new packets.
 *
 * @author bencall
 */
public class RaopHandler implements UdpHandler {

    static final Logger logger = System.getLogger(RaopHandler.class.getName());

    // Constants

    /** Total buffer size (number of frame) */
    public static final int BUFFER_FRAMES = 512;
    /** ALAC will wait till there are START_FILL frames in buffer */
    public static final int START_FILL = 282;
    /** Also in UDPListener (possible to merge it in one place?) */
    public static final int MAX_PACKET = 2048;

    /** RTP payload types of the RAOP control channel */
    private static final int TYPE_TIMING_REQUEST = 0x52;
    private static final int TYPE_TIMING_RESPONSE = 0x53;
    private static final int TYPE_SYNC = 0x54;
    private static final int TYPE_RESEND_REQUEST = 0x55;
    private static final int TYPE_RESEND_RESPONSE = 0x56;
    private static final int TYPE_AUDIO = 0x60;

    /** how often we ask the sender what time it is. Music.app drops a receiver that stays silent */
    private static final long TIMING_INTERVAL = 3;

    /** seconds between the NTP epoch (1900) and the unix epoch (1970) */
    private static final long NTP_EPOCH_OFFSET = 2_208_988_800L;

    /** Sockets */
    private DatagramSocket socket, controlSocket, timingSocket;
    private UdpServer server, controlServer, timingServer;
    private final ScheduledExecutorService timingExecutor =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "raop-timing");
                t.setDaemon(true);
                return t;
            });
    /** client address */
    private final InetAddress rtpClient;
    /** Audio infos and datas */
    private final RaopPacket packet;
    private final RaopBuffer audioBuffer;
    /** The audio player */
    private final RaopSink sink;

    /**
     * Constructor.
     *
     * @param rtpClient the sender, the control and timing channels are driven towards it
     */
    public RaopHandler(RaopPacket packet, InetAddress rtpClient, RaopSink.Buffer sinkBuffer) {
        // Init instance var
        this.packet = packet;
        this.rtpClient = rtpClient;

        // Init functions
        audioBuffer = new RaopBuffer(packet, this::resendRequest);
        this.initRtp();
        sink = new RaopSink(packet, audioBuffer, sinkBuffer);
    }

    public void stop() {
        timingExecutor.shutdownNow();
        sink.stop();
        server.stop();
        controlServer.stop();
        timingServer.stop();
        socket.close();
        controlSocket.close();
        timingSocket.close();
    }

    public void setVolume(double vol) {
        sink.setVolume(vol);
    }

    /**
     * Return the audio port announced in the SETUP response
     */
    public int getServerPort() {
        return socket.getLocalPort();
    }

    /**
     * Return the port the sender has to send its sync packets to
     */
    public int getControlPort() {
        return controlSocket.getLocalPort();
    }

    /**
     * Return the port the sender has to send its timing replies to
     */
    public int getTimingPort() {
        return timingSocket.getLocalPort();
    }

    /**
     * Opens the sockets and begin listening
     */
    private void initRtp() {
        int port = 6000;
        while (true) {
            try {
                socket = new DatagramSocket(port);
                controlSocket = new DatagramSocket(port + 1);
                timingSocket = new DatagramSocket(port + 2);
            } catch (IOException e) {
                closeQuietly(socket);
                closeQuietly(controlSocket);
                port = port + 3;
                continue;
            }
            break;
        }

        server = new UdpServer(socket, this);
        controlServer = new UdpServer(controlSocket, this);
        timingServer = new UdpServer(timingSocket, this);

        // the sender expects the receiver to drive the NTP exchange
        timingExecutor.scheduleAtFixedRate(this::timingRequest, 0, TIMING_INTERVAL, TimeUnit.SECONDS);
    }

    private static void closeQuietly(DatagramSocket socket) {
        if (socket != null) {
            socket.close();
        }
    }

    /**
     * When udpListener gets a packet
     */
    @Override
    public void packetReceived(DatagramSocket socket, DatagramPacket packet) {
        // the top bit is the RTP marker, only the low 7 bits are the payload type
        int type = packet.getData()[1] & 0x7f;
        switch (type) {
        case TYPE_AUDIO, TYPE_RESEND_RESPONSE -> audio(packet, type == TYPE_RESEND_RESPONSE ? 4 : 0);
        case TYPE_SYNC, TYPE_TIMING_RESPONSE -> {
            // nothing to do, we play what arrives. receiving them keeps the sender happy
        }
        default -> logger.log(Level.DEBUG, "unhandled rtp packet type: " + Integer.toHexString(type));
        }
    }

    /**
     * @param off resend responses carry the original packet after a 4 byte header
     */
    private void audio(DatagramPacket packet, int off) {
        // seqno is on two byte
        int seqno = (packet.getData()[2 + off] & 0xff) * 256 + (packet.getData()[3 + off] & 0xff);

        // + les 12 (cfr. RFC RTP: champs a ignorer)
        byte[] pktp = new byte[packet.getLength() - off - 12];
        System.arraycopy(packet.getData(), 12 + off, pktp, 0, pktp.length);

        audioBuffer.putPacketInBuffer(seqno, pktp);
    }

    /**
     * Asks the sender for its clock. We do not discipline playback with it, but a sender that
     * never sees a timing request from the receiver considers the device stalled and pauses.
     */
    private void timingRequest() {
        byte[] request = new byte[32];
        request[0] = (byte) 0x80;
        request[1] = (byte) (TYPE_TIMING_REQUEST | 0x80);
        request[2] = 0x00;
        request[3] = 0x07;
        // reference and received timestamps stay zero, the transmit timestamp is ours
        writeNtpTime(request, 24);

        try {
            timingSocket.send(new DatagramPacket(request, request.length, rtpClient, packet.getTimingPort()));
        } catch (IOException e) {
            logger.log(Level.DEBUG, "timing request failed: " + e.getMessage());
        }
    }

    /** Writes the current time as a 64 bit NTP timestamp. */
    private static void writeNtpTime(byte[] buffer, int offset) {
        long millis = System.currentTimeMillis();
        long seconds = millis / 1000 + NTP_EPOCH_OFFSET;
        long fraction = ((millis % 1000) << 32) / 1000;

        for (int i = 0; i < 4; i++) {
            buffer[offset + i] = (byte) (seconds >>> (8 * (3 - i)));
            buffer[offset + 4 + i] = (byte) (fraction >>> (8 * (3 - i)));
        }
    }

    /**
     * Ask iTunes to resend packet FUNCTIONAL??? NO PROOFS
     *
     * @param first
     * @param last
     */
    private void resendRequest(int first, int last) {
logger.log(Level.DEBUG, "Resend Request: " + first + "::" + last);
        if (last < first) {
            return;
        }

        int len = last - first + 1;
        byte[] request = {
            (byte) 0x80, (byte) (TYPE_RESEND_REQUEST | 0x80), 0x01, 0x00, (byte) ((first & 0xFF00) >> 8), (byte) (first & 0xFF),
            (byte) ((len & 0xFF00) >> 8), (byte) (len & 0xFF)
        };

        try {
            DatagramPacket temp = new DatagramPacket(request, request.length, rtpClient, packet.getControlPort());
            controlSocket.send(temp);

        } catch (IOException e) {
            logger.log(Level.ERROR, e.getMessage(), e);
        }
    }

    /**
     * Flush the audioBuffer
     */
    public void flush() {
        audioBuffer.flush();
    }
}
