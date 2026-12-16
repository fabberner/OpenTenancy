package org.opentenancy.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.opentenancy.shared.api.ConflictException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Addresses entered by administrators must not reach into the installation (requirement 188, decision 548). */
class OutboundAddressesTest {

    /** The installation runs in the Docker network 172.18.0.0/16. */
    private static final List<OutboundAddresses.Network> OWN = List.of(
            new OutboundAddresses.Network(address("172.18.0.8"), 16));

    private static final Map<String, String> DNS = Map.of(
            "db", "172.18.0.5",
            "paperless.lan", "192.168.178.40",
            "mail.example.org", "203.0.113.25",
            "metadata", "169.254.169.254",
            "localhost", "127.0.0.1",
            "rebound.example.org", "172.18.0.7");

    private final OutboundAddresses checked = new OutboundAddresses(true, Set.of(), () -> OWN,
            OutboundAddressesTest::resolve);

    @AfterEach
    void forgetGuardedHosts() {
        OutboundResolverProvider.clear();
    }

    @Test
    void theOwnNetworkLoopbackLinkLocalAndMulticastAreRefused() {
        for (String host : new String[] {"db", "localhost", "127.0.0.1", "[::1]", "::1", "metadata",
                "169.254.169.254", "172.18.0.5", "rebound.example.org", "0.0.0.0", "224.0.0.1", "fe80::1"}) {
            assertThat(checked.allowed(host)).as(host).isFalse();
        }
        assertThatThrownBy(() -> checked.requireAllowed("db")).isInstanceOfSatisfying(ConflictException.class,
                e -> assertThat(e.getBody().getProperties()).containsEntry("code", "ADDRESS_NOT_ALLOWED"));
    }

    @Test
    void theLanAndPublicServersStayAllowed() {
        for (String host : new String[] {"paperless.lan", "192.168.178.40", "10.0.0.2", "mail.example.org",
                "172.19.0.2", "unknown.invalid"}) {
            assertThat(checked.allowed(host)).as(host).isTrue();
        }
    }

    @Test
    void theOperatorAllowsHostsAndTheCheckCanBeSwitchedOff() {
        OutboundAddresses allowing = new OutboundAddresses(true, Set.of(" Paperless ", ""), () -> OWN,
                host -> new InetAddress[] {address("172.18.0.20")});
        assertThat(allowing.allowed("paperless")).isTrue();
        assertThat(allowing.allowed("other")).isFalse();
        OutboundAddresses off = new OutboundAddresses(false, Set.of(), () -> OWN, OutboundAddressesTest::resolve);
        assertThat(off.allowed("db")).isTrue();
        assertThat(off.allowed("localhost")).isTrue();
    }

    @Test
    void networksCompareTheirPrefix() {
        OutboundAddresses.Network network = new OutboundAddresses.Network(address("10.20.30.40"), 20);
        assertThat(network.contains(address("10.20.16.1"))).isTrue();
        assertThat(network.contains(address("10.20.31.255"))).isTrue();
        assertThat(network.contains(address("10.20.32.0"))).isFalse();
        assertThat(network.contains(address("10.20.15.255"))).isFalse();
        assertThat(network.contains(address("::1"))).isFalse();
    }

    private static InetAddress[] resolve(String host) throws UnknownHostException {
        if (DNS.containsKey(host)) {
            return new InetAddress[] {address(DNS.get(host))};
        }
        if (host.endsWith(".invalid")) {
            throw new UnknownHostException(host);
        }
        return new InetAddress[] {InetAddress.ofLiteral(host)};
    }

    private static InetAddress address(String literal) {
        return InetAddress.ofLiteral(literal);
    }
}
