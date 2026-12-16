package org.opentenancy.shared.security;

import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Addresses an organization may let the installation connect to (requirement 188, decision 548): the servers of
 * Paperless-ngx, of mailboxes and of metering companies are entered by administrators, so they must not reach into
 * the installation itself – the database, the document storage, Keycloak or cloud metadata. Refused are loopback,
 * link-local (including 169.254.169.254), multicast, the unspecified address and the networks of the installation's
 * own interfaces (the Docker network); other private addresses stay allowed, since Paperless usually runs in the LAN.
 *
 * <p>On by default and in the self-hosting package; the profiles {@code dev} and {@code desktop}, the local Docker
 * stack and the integration tests switch it off ({@code app.outbound.check}), as they connect to local servers.
 * {@code app.outbound.allowed-hosts} names hosts the operator allows anyway.
 *
 * <p>A host that passes is pinned by {@link OutboundResolverProvider}: later lookups leave out refused addresses, so a
 * changed DNS answer between the check and the connection (DNS rebinding) cannot reach the installation.
 */
@Component
public class OutboundAddresses {

    /** Resolves a host name to its addresses. */
    @FunctionalInterface
    interface Resolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    /** A network of an own interface. */
    record Network(InetAddress address, int prefixLength) {

        boolean contains(InetAddress candidate) {
            byte[] network = address.getAddress();
            byte[] other = candidate.getAddress();
            if (network.length != other.length) {
                return false;
            }
            int bits = prefixLength;
            for (int i = 0; i < network.length && bits > 0; i++, bits -= 8) {
                int mask = bits >= 8 ? 0xFF : (0xFF << (8 - bits)) & 0xFF;
                if ((network[i] & mask) != (other[i] & mask)) {
                    return false;
                }
            }
            return true;
        }
    }

    private final boolean check;
    private final Set<String> allowedHosts;
    private final Supplier<List<Network>> ownNetworks;
    private final Resolver resolver;

    @Autowired
    OutboundAddresses(@Value("${app.outbound.check:true}") boolean check,
            @Value("${app.outbound.allowed-hosts:}") Set<String> allowedHosts) {
        this(check, allowedHosts, OutboundAddresses::interfaceNetworks, InetAddress::getAllByName);
        if (check) {
            requireResolver();
        }
    }

    /** The pinning needs the resolver provider; without it the check could be bypassed, so the start fails. */
    private static void requireResolver() {
        try {
            // The JVM loads the resolver provider at its first lookup.
            InetAddress.getAllByName("localhost");
        } catch (UnknownHostException _) {
            // Only the loading matters.
        }
        if (!OutboundResolverProvider.active()) {
            throw new IllegalStateException("app.outbound.check needs OutboundResolverProvider on the class path; "
                    + "start the application with java -jar on the extracted jar, not through the nested-jar "
                    + "launcher, or switch the check off for local use");
        }
    }

    OutboundAddresses(boolean check, Set<String> allowedHosts, Supplier<List<Network>> ownNetworks,
            Resolver resolver) {
        this.check = check;
        this.allowedHosts = allowedHosts.stream().map(String::strip).filter(h -> !h.isEmpty())
                .map(h -> h.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
        this.ownNetworks = ownNetworks;
        this.resolver = resolver;
    }

    /** Refuses a host entered by a user with the problem {@code ADDRESS_NOT_ALLOWED} (when saving). */
    public void requireAllowed(String host) {
        if (!allowed(host)) {
            throw new ConflictException(ProblemCodes.ADDRESS_NOT_ALLOWED,
                    "The address points into the installation's own network and is not allowed.");
        }
    }

    /**
     * Whether a connection to the host may be made (before every connection, also from jobs). A host that does not
     * resolve is allowed here: the connection itself then fails as unreachable.
     */
    public boolean allowed(String host) {
        if (!check || host == null || host.isBlank()) {
            return true;
        }
        String name = host.strip().toLowerCase(Locale.ROOT);
        if (name.startsWith("[") && name.endsWith("]")) {
            name = name.substring(1, name.length() - 1);
        }
        if (allowedHosts.contains(name)) {
            return true;
        }
        InetAddress[] addresses;
        try {
            addresses = resolver.resolve(name);
        } catch (UnknownHostException _) {
            return true;
        }
        List<Network> own = ownNetworks.get();
        if (Arrays.stream(addresses).anyMatch(address -> refused(address, own))) {
            return false;
        }
        // Later lookups of this host, e.g. by the connection itself, return allowed addresses only.
        return OutboundResolverProvider.guard(name, address -> refused(address, ownNetworks.get()));
    }

    private static boolean refused(InetAddress address, List<Network> own) {
        return address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isAnyLocalAddress()
                || address.isMulticastAddress() || own.stream().anyMatch(network -> network.contains(address));
    }

    /** The networks of the interfaces of this machine (in a container: its Docker networks). */
    static List<Network> interfaceNetworks() {
        List<Network> networks = new ArrayList<>();
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback()) {
                    continue;
                }
                for (InterfaceAddress address : nic.getInterfaceAddresses()) {
                    if (!address.getAddress().isLinkLocalAddress()) {
                        networks.add(new Network(address.getAddress(), address.getNetworkPrefixLength()));
                    }
                }
            }
        } catch (SocketException _) {
            // Without the list only the fixed ranges are refused.
        }
        return networks;
    }
}
