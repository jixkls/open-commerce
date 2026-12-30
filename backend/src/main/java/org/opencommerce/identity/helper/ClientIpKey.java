package org.opencommerce.identity.helper;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;

/** The key under which the failed logins of a client address are counted. */
public final class ClientIpKey {

    private static final String UNKNOWN = "unknown";
    private static final int IPV6_NETWORK_BYTES = 8;
    private static final int IPV6_BYTES = 16;

    private ClientIpKey() {
    }

    public static String of(String clientIp) {
        if (clientIp == null) {
            return UNKNOWN;
        }
        try {
            // ofLiteral never resolves names, and returns IPv4-mapped IPv6 addresses as IPv4.
            InetAddress address = InetAddress.ofLiteral(clientIp);
            if (!(address instanceof Inet6Address)) {
                return address.getHostAddress();
            }
            // A home connection owns a whole /64, so single IPv6 addresses cost an attacker nothing.
            byte[] network = Arrays.copyOf(Arrays.copyOf(address.getAddress(), IPV6_NETWORK_BYTES), IPV6_BYTES);
            return InetAddress.getByAddress(network).getHostAddress() + "/64";
        } catch (IllegalArgumentException | UnknownHostException unparsable) {
            return UNKNOWN;
        }
    }
}
