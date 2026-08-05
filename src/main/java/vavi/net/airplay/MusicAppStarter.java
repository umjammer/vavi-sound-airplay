/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package vavi.net.airplay;

import java.io.IOException;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.Locale;
import java.util.concurrent.TimeUnit;


/**
 * Drives the Music.app of this Mac over AppleScript.
 * <p>
 * Music.app keeps its AirPlay output in {@code current AirPlay devices}, which is settable, so
 * routing is a one liner once it has noticed the receiver. Noticing takes a moment after the
 * announcement, hence the wait.
 * <p>
 * Only tracks that are on this disk can be streamed, cloud only ones are skipped. Playback starts
 * from a stopped state so a track left half played by an earlier run does not end straight away.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (umjammer)
 * @see AutoStart
 */
public class MusicAppStarter implements AirPlayStarter {

    private static final Logger logger = System.getLogger(MusicAppStarter.class.getName());

    /** how long a single osascript call is given */
    private static final int SCRIPT_TIMEOUT = 30;

    /** the output Music.app was set to before we took it over */
    private String previousDevice;

    @Override
    public String getName() {
        return "music";
    }

    @Override
    public boolean isAvailable() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")) {
            return false;
        }
        try {
            // asks the bundle, unlike a "tell application" which would launch Music.app just to
            // find out whether it is there. being available must not have side effects
            return "com.apple.Music".equals(script("id of application \"Music\""));
        } catch (Exception e) {
logger.log(Level.DEBUG, "Music.app is not scriptable here: " + e.getMessage());
            return false;
        }
    }

    @Override
    public void start(String receiverName, boolean play, int timeoutSeconds) throws IOException {
        try {
            awaitDiscovery(receiverName, timeoutSeconds);

            previousDevice = currentDevice();
            if (receiverName.equals(previousDevice)) {
                // an earlier run left us selected, there is nothing of the user's to put back
                previousDevice = null;
            }

            script("tell application \"Music\" to set current AirPlay devices to {AirPlay device \""
                    + receiverName + "\"}");

            if (play && !playLocalTrack()) {
                throw new IOException("Music.app has no track on this disk to play");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while starting Music.app", e);
        }
    }

    @Override
    public void stop() throws IOException {
        try {
            script("tell application \"Music\" to stop");
            if (previousDevice != null && !previousDevice.isEmpty()) {
                script("tell application \"Music\" to set current AirPlay devices to {AirPlay device \""
                        + previousDevice + "\"}");
            } else {
                // device 1 is this computer's own output, it is always there
                script("tell application \"Music\" to set current AirPlay devices to {AirPlay device 1}");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while restoring Music.app", e);
        } finally {
            previousDevice = null;
        }
    }

    /** The output Music.app is set to, empty when it is set to none. */
    private static String currentDevice() throws IOException, InterruptedException {
        return script("""
                tell application "Music"
                  set d to (name of every AirPlay device whose selected is true)
                  if d is {} then return ""
                  return item 1 of d
                end tell""");
    }

    /** Waits until Music.app lists the receiver. It does not appear the instant we announce it. */
    private static void awaitDiscovery(String receiverName, int timeoutSeconds)
            throws IOException, InterruptedException {

        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(timeoutSeconds);
        while (System.currentTimeMillis() < deadline) {
            if (script("tell application \"Music\" to return name of every AirPlay device")
                    .contains(receiverName)) {
                return;
            }
            TimeUnit.SECONDS.sleep(1);
        }
        throw new IOException("Music.app never discovered " + receiverName
                + ", its device list may be stale, restarting it clears that");
    }

    /**
     * Plays the first track that is on this disk. Cloud only tracks cannot be streamed.
     *
     * @return false when the library has none
     */
    private static boolean playLocalTrack() throws IOException, InterruptedException {
        return "ok".equals(script("""
                tell application "Music"
                  stop
                  repeat with i from 1 to 100
                    try
                      set t to track i of library playlist 1
                      if (location of t) is not missing value then
                        play t
                        return "ok"
                      end if
                    end try
                  end repeat
                  return ""
                end tell"""));
    }

    /** Runs an AppleScript and returns its trimmed output. */
    static String script(String source) throws IOException, InterruptedException {
        Process process = new ProcessBuilder("osascript", "-e", source)
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes()).trim();
        if (!process.waitFor(SCRIPT_TIMEOUT, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IOException("osascript timed out: " + source);
        }
        if (process.exitValue() != 0) {
            throw new IOException("osascript failed: " + output);
        }
        return output;
    }
}
