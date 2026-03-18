/*
 * https://github.com/bencall/RPlay
 */

package vavi.net.airplay;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.System.Logger.Level;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EventObject;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.lang.System.Logger;

import vavi.net.airplay.RtspServer.RtspListener.EventType;
import vavi.net.airplay.RtspServer.RtspListener.RtspEvent;
import vavi.util.ByteUtil;


/**
 * starts services
 *
 * @author bencall
 */
public class RtspServer {

    private static final Logger logger = System.getLogger(RtspServer.class.getName());

    private Bonjour mdns;
    private ServerSocket serverSocket = null;
    private final String name;
    private final int port;
    private final transient String password;
    private boolean stopThread = false;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public interface RtspListener {
        class RtspEvent extends EventObject {
            private final Type type;
            public RtspEvent(Object source, Type type) {
                super(source);
                this.type = type;
            }
            public Type getType() {
                return type;
            }
        }
        interface Type {}
        enum EventType implements Type {
            MDNS_ANNOUNCED,
            SERVER_CLOSE,
            CONNECTION_ENDED
        }
        enum RequestType implements Type {
            ANNOUNCE,
            SETUP,
            RECORD,
            PAUSE,
            FLUSH,
            TEARDOWN,
            OPTIONS,
            GET_PARAMETER,
            SET_PARAMETER;
            public static String list() {
                return String.join(", ", Arrays.stream(values()).map(Enum::toString).toArray(String[]::new));
            }
        }
        void update(RtspEvent request);
    }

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
    }

    /** */
    public RtspServer(String name) {
        this(name, null);
    }

    /** */
    public RtspServer(String name, String password) {
        this(name, 5000, password);
    }

    /** */
    public RtspServer(String name, int port, String password) {
        this.name = name;
        this.port = port;
        this.password = password;
    }

    private static byte[] getHardwareAdress() {
        byte[] hwAddr = null;
        InetAddress local;

        try {
            local = InetAddress.getLocalHost();
            NetworkInterface ni = NetworkInterface.getByInetAddress(local);

            if (ni != null) {
                hwAddr = ni.getHardwareAddress();
            }
        } catch (IOException e) {
            logger.log(Level.ERROR, e.getMessage(), e);
        }

        return hwAddr;
    }

    public void start() {
        executor.submit(this::run);
    }

    private void run() {
logger.log(Level.DEBUG, "starting rtsp server...");

        // Setup safe shutdown
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
System.err.println("shutting down...");

            RtspServer.this.stop();

            try {
                RtspServer.this.mdns.stop();
                RtspServer.this.serverSocket.close();

System.err.println("service stopped.");
            } catch (IOException e) {
                //
            }
        }));

        try {
            ExecutorService childExecutor = Executors.newCachedThreadPool();

            // DNS Emitter (Bonjour)
            byte[] hwAddr = getHardwareAdress();
logger.log(Level.DEBUG, "hardware adress: " + Arrays.toString(hwAddr));
            // You need a serial bogus to connect
            if (hwAddr == null) {
                hwAddr = new byte[6];
                for (int i = 0; i < 6; i++) {
                    hwAddr[i] = (byte) (Math.random() * 255);
                }
            }

            // Check if password is set
            mdns = new Bonjour(name, ByteUtil.toHexString(hwAddr), port, password != null);

logger.log(Level.DEBUG, "announced [" + name + "@" + ByteUtil.toHexString(hwAddr) + "]");
            fireUpdate(new RtspEvent(this, EventType.MDNS_ANNOUNCED));

            // We listen for new connections
            try {
                serverSocket = new ServerSocket(port);
            } catch (IOException e) {
logger.log(Level.INFO, "port busy, using default.");
                serverSocket = new ServerSocket();
            }

            serverSocket.setSoTimeout(1000);

logger.log(Level.DEBUG, "service started.");

            while (!stopThread) {
                try {
                    Socket socket = serverSocket.accept();
logger.log(Level.INFO, "accepted connection from " + socket.toString());

                    // Check if password is set
                    RtspHandler handler;
                    if (password == null)
                        handler = new RtspHandler(hwAddr, socket);
                    else
                        handler = new RtspHandler(hwAddr, socket, password);
                    handler.setRaopSink(sink);
                    listeners.forEach(handler::addRtspListener);
                    childExecutor.submit(handler);
                } catch (SocketTimeoutException e) {
                    //
                }
            }

            childExecutor.shutdown();

        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (Throwable t) {
            logger.log(Level.ERROR, t.getMessage(), t);
        } finally {
            try {
                mdns.stop();
                serverSocket.close();
            } catch (IOException e) {
                logger.log(Level.ERROR, e.getMessage(), e);
            }
        }
logger.log(Level.DEBUG, "stopped rtsp server...");
    }

    public void stop() {
        stopThread = true;
        executor.shutdown();
    }
}
