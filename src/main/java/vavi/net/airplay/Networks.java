/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package vavi.net.airplay;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.Optional;


/**
 * Picks the network interface the AirPlay service is published on.
 * <p>
 * {@link InetAddress#getLocalHost()} resolves to the loopback address on many hosts, which makes the
 * announced service unresolvable and its hardware address unusable for the Apple challenge response.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (umjammer)
 */
final class Networks {

    private static final Logger logger = System.getLogger(Networks.class.getName());

    private Networks() {
    }

    /**
     * The first interface that is up, not loopback, not virtual and has an IPv4 address.
     *
     * @return empty when the host has no such interface
     */
    static Optional<NetworkInterface> primaryInterface() {
        try {
            return Collections.list(NetworkInterface.getNetworkInterfaces()).stream()
                    .filter(Networks::isUsable)
                    .filter(ni -> address(ni).isPresent())
                    .findFirst();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean isUsable(NetworkInterface ni) {
        try {
            return ni.isUp() && !ni.isLoopback() && !ni.isVirtual() && !ni.isPointToPoint();
        } catch (IOException e) {
            return false;
        }
    }

    /** The IPv4 address of the given interface. */
    static Optional<InetAddress> address(NetworkInterface ni) {
        return Collections.list(ni.getInetAddresses()).stream()
                .filter(Inet4Address.class::isInstance)
                .filter(a -> !a.isLoopbackAddress() && !a.isLinkLocalAddress())
                .findFirst();
    }

    /** The IPv4 address the service is published on, loopback when the host is offline. */
    static InetAddress primaryAddress() {
        try {
            return primaryInterface().flatMap(Networks::address).orElse(InetAddress.getLocalHost());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The MAC address the service identifier and the Apple challenge response are derived from.
     * A random one is made up when the primary interface does not expose one, as iTunes only needs
     * it to be stable and 6 bytes long.
     */
    static byte[] hardwareAddress() {
        byte[] hwAddr = primaryInterface().map(ni -> {
            try {
                return ni.getHardwareAddress();
            } catch (IOException e) {
                return null;
            }
        }).orElse(null);

        if (hwAddr == null || hwAddr.length != 6) {
logger.log(Level.WARNING, "no hardware address available, using a random one");
            hwAddr = new byte[6];
            for (int i = 0; i < hwAddr.length; i++) {
                hwAddr[i] = (byte) (Math.random() * 255);
            }
        }
        return hwAddr;
    }
}
