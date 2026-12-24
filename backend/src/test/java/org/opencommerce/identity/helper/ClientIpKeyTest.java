package org.opencommerce.identity.helper;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ClientIpKeyTest {

    @Test
    void ipv4IsKeptAsIs() {
        assertThat(ClientIpKey.of("203.0.113.7")).isEqualTo("203.0.113.7");
    }

    @Test
    void ipv6AddressesOfTheSame64NetworkShareTheKey() {
        String key = ClientIpKey.of("2001:db8:1:2::1");

        assertThat(key).isEqualTo("2001:db8:1:2:0:0:0:0/64");
        assertThat(ClientIpKey.of("2001:0DB8:0001:0002:ffff:ffff:ffff:ffff")).isEqualTo(key);
        assertThat(ClientIpKey.of("2001:db8:1:3::1")).isNotEqualTo(key);
    }

    @Test
    void ipv4MappedIpv6BehavesAsIpv4() {
        assertThat(ClientIpKey.of("::ffff:203.0.113.7")).isEqualTo("203.0.113.7");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"localhost", "example.com", "203.0.113.7:443", "999.1.1.1", "not an address"})
    void anythingElseSharesOneKey(String clientIp) {
        assertThat(ClientIpKey.of(clientIp)).isEqualTo("unknown");
    }
}
