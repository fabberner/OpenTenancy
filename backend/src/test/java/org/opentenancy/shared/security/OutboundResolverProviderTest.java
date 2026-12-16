package org.opentenancy.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** A host that passed the check cannot be rebound into the installation (finding 5.1 of the open-source audit). */
class OutboundResolverProviderTest {

    private static final List<OutboundAddresses.Network> OWN = List.of(
            new OutboundAddresses.Network(InetAddress.ofLiteral("172.18.0.8"), 16));

    /** What the DNS answers now; a test changes it after the check. */
    private final Map<String, List<String>> dns = new HashMap<>();

    private final OutboundAddresses checked = new OutboundAddresses(true, Set.of(), () -> OWN,
            host -> lookup(host).toArray(InetAddress[]::new));

    private final InetAddressResolver resolver = new OutboundResolverProvider.Guarded(new InetAddressResolver() {
        @Override
        public Stream<InetAddress> lookupByName(String host, LookupPolicy policy) throws UnknownHostException {
            return lookup(host).stream();
        }

        @Override
        public String lookupByAddress(byte[] address) {
            return "reverse";
        }
    });

    @AfterEach
    void forgetGuardedHosts() {
        OutboundResolverProvider.clear();
    }

    @Test
    void aReboundHostResolvesToItsAllowedAddressesOnly() throws UnknownHostException {
        dns.put("rebind.example.org", List.of("203.0.113.25"));
        assertThat(checked.allowed("Rebind.example.org")).isTrue();

        // The DNS answer changes before the connection: into the installation, or partly.
        dns.put("rebind.example.org", List.of("172.18.0.5"));
        assertThatThrownBy(() -> resolver.lookupByName("rebind.example.org", policy()))
                .isInstanceOf(UnknownHostException.class);
        dns.put("rebind.example.org", List.of("172.18.0.5", "203.0.113.26", "127.0.0.1"));
        assertThat(resolver.lookupByName("REBIND.example.org", policy()).map(InetAddress::getHostAddress))
                .containsExactly("203.0.113.26");
    }

    @Test
    void otherHostsAreNotChanged() throws UnknownHostException {
        dns.put("db", List.of("172.18.0.5"));
        assertThat(checked.allowed("db")).isFalse();
        assertThat(resolver.lookupByName("db", policy()).map(InetAddress::getHostAddress))
                .containsExactly("172.18.0.5");
        assertThat(resolver.lookupByAddress(new byte[] {1, 2, 3, 4})).isEqualTo("reverse");
    }

    @Test
    void newHostsAreRefusedWhenTheListIsFull() {
        for (int i = 0; i < OutboundResolverProvider.MAX_HOSTS; i++) {
            assertThat(OutboundResolverProvider.guard("host" + i + ".example.org", address -> false)).isTrue();
        }
        assertThat(OutboundResolverProvider.guard("host1.example.org", address -> false)).isTrue();
        dns.put("one-more.example.org", List.of("203.0.113.25"));
        assertThat(checked.allowed("one-more.example.org")).isFalse();
    }

    @Test
    void theJvmUsesTheProviderFromTheClassPath() throws UnknownHostException {
        InetAddress.getAllByName("localhost");
        assertThat(OutboundResolverProvider.active()).isTrue();
    }

    private List<InetAddress> lookup(String host) throws UnknownHostException {
        List<String> answer = dns.get(host.toLowerCase(Locale.ROOT));
        if (answer == null) {
            throw new UnknownHostException(host);
        }
        return answer.stream().map(InetAddress::ofLiteral).toList();
    }

    private static InetAddressResolver.LookupPolicy policy() {
        return InetAddressResolver.LookupPolicy.of(InetAddressResolver.LookupPolicy.IPV4);
    }
}
