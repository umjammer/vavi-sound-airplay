/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package vavi.net.airplay;

import java.io.IOException;


/**
 * Drives an AirPlay sender running on this host into streaming to a receiver we announce.
 * <p>
 * A receiver is useless until something is pointed at it, and doing that by hand every time is
 * tedious when developing or when the receiver is the only output on a headless box. An
 * implementation knows how to talk to one sender: which output it is set to, and how to make it
 * play. Music.app is the one that ships here, see {@link MusicAppStarter}.
 * <p>
 * Implementations are found with {@link java.util.ServiceLoader}, so a new sender only needs a class
 * and a line in {@code META-INF/services/vavi.net.airplay.AirPlayStarter}. They are picked and
 * driven by {@link AutoStart}, never instantiated directly.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (umjammer)
 */
public interface AirPlayStarter {

    /**
     * The name {@link AutoStart#CLIENT} is matched against, e.g. {@code "music"}.
     * Keep it short, lower case and stable, it is part of the configuration surface.
     */
    String getName();

    /**
     * Whether the sender this drives is installed on this host and can be controlled.
     * Must not throw, and must be cheap enough to call while choosing between implementations.
     */
    boolean isAvailable();

    /**
     * Points the sender at the receiver and, when asked, makes it play.
     * <p>
     * The receiver has just been announced, so an implementation has to wait for the sender to
     * notice it rather than assume it is already listed.
     *
     * @param receiverName the name the receiver is announced under, without the hardware address
     * @param play also begin playback, rather than only routing the output
     * @param timeoutSeconds how long to wait for the sender to discover the receiver
     * @throws IOException when the sender could not be driven, including when it never saw us
     */
    void start(String receiverName, boolean play, int timeoutSeconds) throws IOException;

    /**
     * Puts the sender's output back where it was before {@link #start}.
     * Called on receiver shutdown, and must be harmless when start never ran or already failed.
     */
    void stop() throws IOException;
}
