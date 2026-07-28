/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package vavi.net.airplay;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import vavi.util.Debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Streams from the Music.app running on this machine into an emulated AirPort Express.
 * <p>
 * The receiver points Music.app at itself through {@link AutoStart}, so this covers the auto start
 * path as well as the streaming. What is asserted is that audio keeps arriving, not just that it
 * starts, because a receiver that gets the RTSP framing or the timing channel wrong streams for a
 * few seconds and is then dropped by Music.app.
 * <p>
 * This needs a real Music.app with at least one local track, so it only runs when asked for:
 * <pre>
 *  $ MUSIC_APP_TEST=true mvn test -Dtest=MusicAppTest
 * </pre>
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (umjammer)
 */
@EnabledOnOs(OS.MAC)
@EnabledIfEnvironmentVariable(named = "MUSIC_APP_TEST", matches = "true")
class MusicAppTest {

    /** the name the receiver is announced under */
    private static final String RECEIVER = "VaviAirPlayTest";

    /** how long Music.app is given to notice the announcement and start streaming */
    private static final Duration STREAM_TIMEOUT = Duration.ofSeconds(60);

    /** how long the stream has to survive. the pre-fix receiver was dropped after about 10 s */
    private static final Duration SUSTAIN = Duration.ofSeconds(25);

    private RtspServer server;

    /** total bytes of decoded pcm handed to the sink */
    private final AtomicLong received = new AtomicLong();

    /** counted down as soon as the first audio arrives */
    private final CountDownLatch streaming = new CountDownLatch(1);

    @BeforeEach
    void setUp() {
        assumeTrue(new MusicAppStarter().isAvailable(), "Music.app is not scriptable here");

        System.setProperty(AutoStart.ENABLED, "true");
        System.setProperty(AutoStart.CLIENT, "music");
        System.setProperty(AutoStart.PLAY, "true");
        System.setProperty(AutoStart.TIMEOUT, "30");

        server = new RtspServer(RECEIVER);
        server.setRaopSink((b, ofs, len) -> {
            if (received.addAndGet(len) > 0) {
                streaming.countDown();
            }
            return len;
        });
        server.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (server != null) {
            // stopping the server unannounces the receiver and hands Music.app its output back
            server.stop();
            TimeUnit.SECONDS.sleep(3);
        }
        System.clearProperty(AutoStart.ENABLED);
        System.clearProperty(AutoStart.CLIENT);
        System.clearProperty(AutoStart.PLAY);
        System.clearProperty(AutoStart.TIMEOUT);
    }

    @Test
    @DisplayName("Music.app is auto started and keeps streaming")
    void musicAppStreams() throws Exception {
        assertTrue(streaming.await(STREAM_TIMEOUT.toSeconds(), TimeUnit.SECONDS),
                "no audio arrived within " + STREAM_TIMEOUT.toSeconds() + "s, auto start did not take");

        long atStart = received.get();
Debug.println("streaming started, " + atStart + " bytes so far");

        TimeUnit.SECONDS.sleep(SUSTAIN.toSeconds());

        assertEquals("playing", MusicAppStarter.script("tell application \"Music\" to return player state as text"),
                "Music.app stopped streaming, the receiver was dropped");
        assertTrue(received.get() > atStart,
                "audio stopped arriving after " + SUSTAIN.toSeconds() + "s");
Debug.println("sustained, " + received.get() + " bytes total");
    }
}
