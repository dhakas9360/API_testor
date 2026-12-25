package com.pulsewatch.common;

import java.net.InetAddress;
import java.net.UnknownHostException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Tells whether other computers can reach this server, in which case the stricter rules for hosting apply. */
@Component
public class ServerAddress {

    private final boolean localOnly;

    /** @param address the address the server listens on; empty means all of them */
    public ServerAddress(@Value("${server.address:}") String address) {
        try {
            this.localOnly = !address.isBlank() && InetAddress.getByName(address.strip()).isLoopbackAddress();
        } catch (UnknownHostException e) {
            throw new IllegalStateException("server.address is not a valid address: " + address, e);
        }
    }

    public boolean isLocalOnly() {
        return localOnly;
    }
}
