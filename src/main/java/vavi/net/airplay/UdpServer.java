/*
 * https://github.com/bencall/RPlay
 */

package vavi.net.airplay;

import java.io.IOException;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


/**
 * Listen on a given socket
 *
 * @author bencall
 */
public class UdpServer {

    private static final Logger logger = System.getLogger(UdpServer.class.getName());

    public interface UdpHandler {
        void packetReceived(DatagramSocket socket, DatagramPacket packet);
    }

    // Constants
    public static final int MAX_PACKET = 2048;
    // Instance variables
    private final DatagramSocket socket;
    private final UdpHandler handler;
    private volatile boolean stopThread = false;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public UdpServer(DatagramSocket socket, UdpHandler handler) {
        this.socket = socket;
        this.handler = handler;
        this.executor.submit(this::run);
    }

    private void run() {
        while (!stopThread) {
            byte[] buffer = new byte[MAX_PACKET];
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
                handler.packetReceived(socket, packet);
            } catch (IOException e) {
                if (stopThread || socket.isClosed()) {
                    // closing the socket is how the loop is woken up
                    break;
                }
                logger.log(Level.ERROR, e.getMessage(), e);
            }
        }
    }

    public void stop() {
        this.stopThread = true;
        this.executor.shutdown();
    }
}
