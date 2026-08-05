/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package vavi.net.airplay;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.stream.StreamSupport;


/**
 * Asks a sender on this host to start streaming to the receiver, right after it is announced.
 * <p>
 * Off unless switched on, because it reaches out and changes the state of another application:
 *
 * <pre>
 *  -Dvavi.net.airplay.autostart=true
 * </pre>
 *
 * The sender is chosen by {@link #CLIENT}, or is the first {@link AirPlayStarter} that reports
 * itself available when that is not set. {@link #PLAY} routes the output without starting playback
 * when set to false, and {@link #TIMEOUT} bounds the wait for the sender to notice the receiver.
 * <p>
 * Failing to auto start is never fatal. The receiver stays announced and can still be selected by
 * hand, which is what happens on a host with no sender this knows how to drive.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (umjammer)
 */
public final class AutoStart {

    private static final Logger logger = System.getLogger(AutoStart.class.getName());

    /** the kill switch. nothing is driven unless this is {@code true}, defaults to off */
    public static final String ENABLED = "vavi.net.airplay.autostart";

    /** {@link AirPlayStarter#getName()} of the sender to drive, defaults to the first available */
    public static final String CLIENT = "vavi.net.airplay.autostart.client";

    /** whether to begin playback as well as routing the output, defaults to {@code true} */
    public static final String PLAY = "vavi.net.airplay.autostart.play";

    /** seconds to wait for the sender to discover the receiver, defaults to 30 */
    public static final String TIMEOUT = "vavi.net.airplay.autostart.timeout";

    private static final int DEFAULT_TIMEOUT = 30;

    /** the sender being driven, null until start succeeds */
    private volatile AirPlayStarter started;

    /** Whether auto start is switched on at all. */
    public static boolean isEnabled() {
        return Boolean.getBoolean(ENABLED);
    }

    /**
     * The starter to drive: the one named by {@link #CLIENT}, else the first available one.
     */
    static Optional<AirPlayStarter> find() {
        ServiceLoader<AirPlayStarter> loader = ServiceLoader.load(AirPlayStarter.class);
        String wanted = System.getProperty(CLIENT);

        return StreamSupport.stream(loader.spliterator(), false)
                .filter(s -> wanted == null || wanted.equals(s.getName()))
                .filter(AirPlayStarter::isAvailable)
                .findFirst();
    }

    /**
     * Drives a sender at the receiver, on a thread of its own so the caller can get on with
     * accepting connections. Does nothing when switched off.
     *
     * @param receiverName the name the receiver is announced under
     */
    public void start(String receiverName) {
        if (!isEnabled()) {
            return;
        }

        Optional<AirPlayStarter> starter = find();
        if (starter.isEmpty()) {
            logger.log(Level.WARNING, "auto start is on but no sender is available"
                    + (System.getProperty(CLIENT) != null ? " named " + System.getProperty(CLIENT) : ""));
            return;
        }

        Thread thread = new Thread(() -> run(starter.get(), receiverName), "airplay-autostart");
        thread.setDaemon(true);
        thread.start();
    }

    private void run(AirPlayStarter starter, String receiverName) {
        boolean play = Boolean.parseBoolean(System.getProperty(PLAY, "true"));
        int timeout = timeout();

logger.log(Level.INFO, "auto starting " + starter.getName() + " on " + receiverName);
        try {
            starter.start(receiverName, play, timeout);
            started = starter;
logger.log(Level.INFO, "auto started " + starter.getName());
        } catch (Exception e) {
            // the receiver is announced either way, it can still be selected by hand
            logger.log(Level.WARNING, "could not auto start " + starter.getName() + ": " + e.getMessage());
        }
    }

    private static int timeout() {
        try {
            return Integer.parseInt(System.getProperty(TIMEOUT, String.valueOf(DEFAULT_TIMEOUT)));
        } catch (NumberFormatException e) {
            return DEFAULT_TIMEOUT;
        }
    }

    /**
     * Puts back whatever was changed. Safe to call when nothing was ever started.
     */
    public void stop() {
        AirPlayStarter starter = started;
        started = null;
        if (starter == null) {
            return;
        }
        try {
            starter.stop();
logger.log(Level.INFO, "auto stopped " + starter.getName());
        } catch (Exception e) {
            logger.log(Level.WARNING, "could not restore " + starter.getName() + ": " + e.getMessage());
        }
    }
}
