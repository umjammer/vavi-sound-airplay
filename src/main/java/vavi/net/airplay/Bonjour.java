/*
 * https://github.com/bencall/RPlay
 */

package vavi.net.airplay;

import java.io.IOException;
import java.lang.System.Logger;
import java.net.InetAddress;
import java.util.HashMap;
import java.util.Map;
import java.lang.System.Logger.Level;

import javax.jmdns.JmDNS;
import javax.jmdns.ServiceInfo;


/**
 * Bonjour transmitter for iTunes to detect the airport terminal
 *
 * @author bencall
 */
public class Bonjour {

    private static final Logger logger = System.getLogger(Bonjour.class.getName());

    /** the RAOP service type recent Music.app browses for */
    private static final String TYPE = "_raop._tcp.local.";

    /**
     * AirPort Express firmware version. Recent Music.app refuses receivers announcing an
     * ancient one, so we claim the last AirPlay 1 capable firmware, like shairport-sync does.
     */
    private static final String SOURCE_VERSION = "105.1";

    /** the model recent Music.app expects an AirPlay 1 audio receiver to be */
    private static final String MODEL = "AirPort10,115";

    private final JmDNS mdns;
    private final ServiceInfo info;

    public Bonjour(String name, String identifier, int port, boolean pass) throws IOException {

        // Set up TXT Record
        Map<String, String> txtRec = new HashMap<>();
        txtRec.put("txtvers", "1");
        // number of audio channels
        txtRec.put("ch", "2");
        // supported audio codecs: PCM, ALAC
        txtRec.put("cn", "0,1");
        // digest authentication is understood
        txtRec.put("da", "true");
        // supported encryption types: none, RSA. no FairPlay, so senders stay on the AirPlay 1 flow
        txtRec.put("et", "0,1");
        // encryption key is sent in ANNOUNCE
        txtRec.put("ek", "1");
        // supported metadata: text, artwork, progress
        txtRec.put("md", "0,1,2");
        txtRec.put("pw", String.valueOf(pass));
        txtRec.put("sm", "false");
        txtRec.put("sr", "44100");
        txtRec.put("ss", "16");
        txtRec.put("sv", "false");
        txtRec.put("tp", "UDP");
        // AirTunes protocol version. "3" is pre-iOS 4 and is rejected by recent senders
        txtRec.put("vn", "65537");
        txtRec.put("vs", SOURCE_VERSION);
        txtRec.put("am", MODEL);
        txtRec.put("fv", "76400.10");

        // Zeroconf registration. jmdns bound to the loopback address announces a service that
        // cannot be resolved, so publish on the address the sender can actually reach.
        InetAddress address = Networks.primaryAddress();
        mdns = JmDNS.create(address, address.getHostName());

        info = ServiceInfo.create(TYPE, identifier + "@" + name, port, 0, 0, txtRec);
logger.log(Level.DEBUG, info);

        mdns.registerService(info);
logger.log(Level.DEBUG, "service registered on " + address);
    }

    /**
     * Stop service publishing
     */
    public void stop() throws IOException {
        mdns.unregisterService(info);
        mdns.close();
    }
}
