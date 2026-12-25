package com.pulsewatch.engine;

import java.net.Inet4Address;
import java.net.InetAddress;

/** Recognises addresses on the public internet, as opposed to private networks and cloud metadata services. */
final class PublicAddress {

    private PublicAddress() {
    }

    static boolean isPublic(InetAddress address) {
        if (address.isLoopbackAddress() || address.isAnyLocalAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        int a = bytes[0] & 0xff;
        int b = bytes[1] & 0xff;
        if (address instanceof Inet4Address) {
            return a != 0 && a < 240
                    && !(a == 100 && b >= 64 && b < 128) // shared by providers
                    && !(a == 192 && b == 0 && bytes[2] == 0) // protocol assignments
                    && !(a == 198 && (b == 18 || b == 19)); // benchmarking
        }
        // Only 2000::/3 is public. 6to4 (2002::/16) and Teredo (2001:0::/32) can wrap a private IPv4 address.
        boolean wrapsIpv4 = a == 0x20 && (b == 0x02 || (b == 0x01 && bytes[2] == 0 && bytes[3] == 0));
        return (a & 0xe0) == 0x20 && !wrapsIpv4;
    }
}
