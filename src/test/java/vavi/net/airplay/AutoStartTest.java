/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package vavi.net.airplay;

import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The auto start configuration surface. Drives nothing, so it runs anywhere.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (umjammer)
 */
class AutoStartTest {

    @AfterEach
    void tearDown() {
        System.clearProperty(AutoStart.ENABLED);
        System.clearProperty(AutoStart.CLIENT);
    }

    @Test
    @DisplayName("off unless switched on")
    void killSwitch() {
        assertFalse(AutoStart.isEnabled(), "auto start must be off by default");

        System.setProperty(AutoStart.ENABLED, "true");
        assertTrue(AutoStart.isEnabled());

        System.setProperty(AutoStart.ENABLED, "false");
        assertFalse(AutoStart.isEnabled());
    }

    @Test
    @DisplayName("starting while off drives nothing")
    void startWhileOff() {
        // would block for the discovery timeout if it drove anything
        new AutoStart().start("nowhere");
        new AutoStart().stop();
    }

    @Test
    @DisplayName("an unknown client name resolves to nothing")
    void unknownClient() {
        System.setProperty(AutoStart.CLIENT, "no-such-sender");
        assertEquals(Optional.empty(), AutoStart.find());
    }

    @Test
    @DisplayName("the bundled starter is registered")
    void serviceIsRegistered() {
        System.setProperty(AutoStart.CLIENT, "music");
        // available only on a Mac, but it has to be loadable everywhere
        assertTrue(java.util.ServiceLoader.load(AirPlayStarter.class).stream()
                .anyMatch(p -> p.type() == MusicAppStarter.class),
                "MusicAppStarter is not in META-INF/services");
    }
}
