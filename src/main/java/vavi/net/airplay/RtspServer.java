/*
 * https://github.com/bencall/RPlay
 */

package vavi.net.airplay;

import java.io.IOException;
import java.lang.System.Logger.Level;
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
    private final AutoStart autoStart = new AutoStart();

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

    public void start() {
        executor.submit(this::run);
    }

    /** how many ports above the requested one are tried before giving up */
    private static final int PORT_SEARCH_RANGE = 32;

    /**
     * Binds the requested port, or the next free one above it. macOS runs its own AirPlay receiver
     * on 5000, so insisting on the default would leave us without a listening socket.
     * <p>
     * The search has to be deterministic rather than ephemeral: the service keeps its name across
     * restarts, so a sender holding a cached record from an earlier run would otherwise connect to
     * whatever port that run happened to get, and silently stream into nothing.
     */
    private static ServerSocket bind(int port) throws IOException {
        for (int candidate = port; candidate < port + PORT_SEARCH_RANGE; candidate++) {
            try {
                ServerSocket socket = new ServerSocket(candidate);
                if (candidate != port) {
logger.log(Level.INFO, "port " + port + " is busy, bound " + candidate + " instead.");
                }
                return socket;
            } catch (IOException e) {
                // taken, try the next one
            }
        }
        throw new IOException("no free port in " + port + ".." + (port + PORT_SEARCH_RANGE - 1));
    }

    private void run() {
logger.log(Level.DEBUG, "starting rtsp server...");

        // Setup safe shutdown
        Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown));

        try {
            ExecutorService childExecutor = Executors.newCachedThreadPool();

            // We listen for new connections. bind before announcing, the announcement has to
            // carry the port we actually got.
            ServerSocket listening = bind(port);
            listening.setSoTimeout(1000);
            serverSocket = listening;

            byte[] hwAddr = Networks.hardwareAddress();
logger.log(Level.DEBUG, "hardware adress: " + Arrays.toString(hwAddr));

            // DNS Emitter (Bonjour). Check if password is set
            String identifier = ByteUtil.toHexString(hwAddr).toUpperCase();
            mdns = new Bonjour(name, identifier, listening.getLocalPort(), password != null);

logger.log(Level.INFO, "announced [" + identifier + "@" + name + "] on port " + listening.getLocalPort());
            fireUpdate(new RtspEvent(this, EventType.MDNS_ANNOUNCED));

            // nothing streams to a receiver until a sender is pointed at it. off unless asked for,
            // and driven on its own thread, we have connections to accept
            autoStart.start(name);

logger.log(Level.DEBUG, "service started.");

            while (!stopThread) {
                try {
                    Socket socket = listening.accept();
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

        } catch (Throwable t) {
            // this runs in an executor, an exception left to the future would be lost silently
            logger.log(Level.ERROR, t.getMessage(), t);
        } finally {
            shutdown();
        }
logger.log(Level.DEBUG, "stopped rtsp server...");
    }

    /** Unannounces the service and closes the listening socket. Safe to call more than once. */
    private synchronized void shutdown() {
        stopThread = true;

        // put the sender's output back before the receiver it points at disappears
        autoStart.stop();

        if (mdns != null) {
            try {
                mdns.stop();
            } catch (IOException e) {
                logger.log(Level.ERROR, e.getMessage(), e);
            }
            mdns = null;
        }
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                logger.log(Level.ERROR, e.getMessage(), e);
            }
            serverSocket = null;
        }
    }

    public void stop() {
        stopThread = true;
        executor.shutdown();
    }
}
