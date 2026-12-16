package org.opentenancy.shared.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolverProvider;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Pins the addresses of servers entered by users (finding 5.1 of the open-source audit, requirement 188): once
 * {@link OutboundAddresses} has allowed a host, every later lookup of that host in this JVM leaves out the addresses
 * the check refuses. A host whose DNS answer changes between the check and the connection (DNS rebinding) therefore
 * cannot lead a connection into the installation. Registered as a service in
 * {@code META-INF/services/java.net.spi.InetAddressResolverProvider}; the JVM loads it from the class path at the first
 * lookup, so the application must not be started through Spring Boot's nested-jar launcher when the check is on.
 */
public final class OutboundResolverProvider extends InetAddressResolverProvider {

    /** Hosts kept at most; beyond that, new hosts are refused so the map stays bounded. */
    static final int MAX_HOSTS = 10_000;

    private static final Map<String, Predicate<InetAddress>> GUARDED = new ConcurrentHashMap<>();
    private static volatile boolean active;

    /** Whether the JVM uses this provider (false when it was not found on the class path). */
    static boolean active() {
        return active;
    }

    /**
     * Guards a host: its lookups leave out the addresses {@code refused} matches. False when the map is full and the
     * host is not guarded yet.
     */
    static boolean guard(String host, Predicate<InetAddress> refused) {
        String name = host.toLowerCase(Locale.ROOT);
        if (!GUARDED.containsKey(name) && GUARDED.size() >= MAX_HOSTS) {
            return false;
        }
        GUARDED.putIfAbsent(name, refused);
        return true;
    }

    /** Forgets all guarded hosts (tests). */
    static void clear() {
        GUARDED.clear();
    }

    @Override
    public InetAddressResolver get(Configuration configuration) {
        active = true;
        return new Guarded(configuration.builtinResolver());
    }

    @Override
    public String name() {
        return "OpenTenancy outbound addresses";
    }

    /** The built-in resolver, with the refused addresses of guarded hosts left out. */
    record Guarded(InetAddressResolver builtin) implements InetAddressResolver {

        @Override
        public Stream<InetAddress> lookupByName(String host, LookupPolicy policy) throws UnknownHostException {
            Predicate<InetAddress> refused = GUARDED.get(host.toLowerCase(Locale.ROOT));
            if (refused == null) {
                return builtin.lookupByName(host, policy);
            }
            List<InetAddress> allowed = builtin.lookupByName(host, policy).filter(refused.negate()).toList();
            if (allowed.isEmpty()) {
                throw new UnknownHostException(host + ": no allowed address");
            }
            return allowed.stream();
        }

        @Override
        public String lookupByAddress(byte[] address) throws UnknownHostException {
            return builtin.lookupByAddress(address);
        }
    }
}
