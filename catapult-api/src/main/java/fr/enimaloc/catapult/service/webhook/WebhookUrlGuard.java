package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;

/**
 * Keeps members' webhooks from making Catapult call its own network: the URL is checked when saved (shape, https, no
 * literal private address), and its host's addresses again before every delivery, since DNS can change in between.
 * {@code catapult.webhooks.allow-http} (dev and mock only) also lets http and loopback through, for local receivers.
 */
@Component
public class WebhookUrlGuard {

    static final int MAX_LENGTH = 2048;

    /** Resolves a host to all its addresses; null or an exception when it does not resolve. */
    @FunctionalInterface
    public interface Resolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private final boolean allowHttp;
    private final Resolver resolver;

    @Autowired
    public WebhookUrlGuard(@Value("${catapult.webhooks.allow-http:false}") boolean allowHttp) {
        this(allowHttp, InetAddress::getAllByName);
    }

    WebhookUrlGuard(boolean allowHttp, Resolver resolver) {
        this.allowHttp = allowHttp;
        this.resolver = resolver;
    }

    /** {@code raw} as a URI, refused with {@link ErrorCode#WEBHOOK_URL_INVALID} when it may not be a webhook. */
    public URI validate(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > MAX_LENGTH) {
            throw invalid("The URL is empty or longer than " + MAX_LENGTH + " characters");
        }
        URI uri;
        try {
            uri = new URI(raw.strip());
        } catch (URISyntaxException e) {
            throw invalid("The URL is malformed");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !(allowHttp && scheme.equals("http"))) {
            throw invalid("The URL must start with https://");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw invalid("The URL has no host");
        }
        if (uri.getRawUserInfo() != null) {
            throw invalid("The URL may not hold a user name or password");
        }
        if (uri.getPort() == 0 || uri.getPort() > 65535) {
            throw invalid("The URL's port is invalid");
        }
        if (uri.getHost().matches("[\\d.]+") && !isCanonicalIpv4(uri.getHost())) {
            throw invalid("The URL's host is a number but not an IP address written in full");
        }
        InetAddress literal = literalAddress(uri.getHost());
        if (literal != null && blocked(literal)) {
            throw invalid("The URL points at a private address");
        }
        return uri;
    }

    /** Throws {@link BlockedAddressException} when one of {@code uri}'s host addresses may not be called. */
    public void checkResolved(URI uri) {
        allowedAddresses(uri.getHost());
    }

    /**
     * {@code host}'s addresses, all of them callable: the very ones a delivery connects to, so that DNS cannot answer
     * differently between this check and the connection. Throws {@link BlockedAddressException} otherwise.
     */
    public List<InetAddress> allowedAddresses(String host) {
        InetAddress[] addresses;
        try {
            addresses = resolver.resolve(host);
        } catch (UnknownHostException e) {
            addresses = null;
        }
        if (addresses == null || addresses.length == 0) {
            throw new BlockedAddressException(BlockedAddressException.UNKNOWN_HOST);
        }
        for (InetAddress address : addresses) {
            if (blocked(address)) {
                throw new BlockedAddressException(BlockedAddressException.BLOCKED_ADDRESS);
            }
        }
        return List.of(addresses);
    }

    private boolean blocked(InetAddress address) {
        if (allowHttp && address.isLoopbackAddress()) {
            return false;
        }
        return isBlocked(address);
    }

    /** Whether Catapult never calls {@code address}: anything but a public unicast address. */
    static boolean isBlocked(InetAddress address) {
        if (address.isLoopbackAddress() || address.isAnyLocalAddress() || address.isSiteLocalAddress()
                || address.isLinkLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] b = address.getAddress();
        if (address instanceof Inet6Address) {
            // the IPv6 forms that carry an IPv4 address: judged by it
            if (isIpv4Mapped(b) || isIpv4Compatible(b) || isNat64WellKnown(b)) {
                return isBlockedIpv4(new byte[]{b[12], b[13], b[14], b[15]});
            }
            if ((b[0] & 0xFF) == 0x20 && (b[1] & 0xFF) == 0x02) { // 2002::/16, 6to4
                return isBlockedIpv4(new byte[]{b[2], b[3], b[4], b[5]});
            }
            if ((b[0] & 0xFF) == 0x20 && (b[1] & 0xFF) == 0x01 && b[2] == 0 && b[3] == 0) {
                return true; // 2001::/32, Teredo: its IPv4 address is obfuscated, never called
            }
            if (b[0] == 0 && (b[1] & 0xFF) == 0x64 && (b[2] & 0xFF) == 0xFF && (b[3] & 0xFF) == 0x9B
                    && b[4] == 0 && (b[5] & 0xFF) == 0x01) {
                return true; // 64:ff9b:1::/48, local-use NAT64
            }
            return (b[0] & 0xFE) == 0xFC; // fc00::/7, unique local
        }
        return address instanceof Inet4Address && isBlockedIpv4(b);
    }

    private static boolean isIpv4Mapped(byte[] b) {
        for (int i = 0; i < 10; i++) {
            if (b[i] != 0) {
                return false;
            }
        }
        return (b[10] & 0xFF) == 0xFF && (b[11] & 0xFF) == 0xFF;
    }

    /** ::a.b.c.d, the deprecated IPv4-compatible form (:: and ::1 are caught before). */
    private static boolean isIpv4Compatible(byte[] b) {
        for (int i = 0; i < 12; i++) {
            if (b[i] != 0) {
                return false;
            }
        }
        return true;
    }

    /** 64:ff9b::/96, the well-known NAT64 prefix. */
    private static boolean isNat64WellKnown(byte[] b) {
        if (b[0] != 0 || (b[1] & 0xFF) != 0x64 || (b[2] & 0xFF) != 0xFF || (b[3] & 0xFF) != 0x9B) {
            return false;
        }
        for (int i = 4; i < 12; i++) {
            if (b[i] != 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean isBlockedIpv4(byte[] b) {
        int first = b[0] & 0xFF;
        int second = b[1] & 0xFF;
        return first == 0                                       // 0.0.0.0/8
                || first == 10                                  // 10.0.0.0/8
                || first == 127                                 // loopback
                || (first == 100 && second >= 64 && second <= 127) // 100.64.0.0/10, CGNAT
                || (first == 169 && second == 254)              // link local, cloud metadata
                || (first == 172 && second >= 16 && second <= 31) // 172.16.0.0/12
                || (first == 192 && second == 168)              // 192.168.0.0/16
                || (first == 192 && second == 0 && (b[2] & 0xFF) == 0) // 192.0.0.0/24
                || (first == 198 && (second == 18 || second == 19)) // 198.18.0.0/15, benchmarking
                || first >= 224;                                // multicast, 240.0.0.0/4, broadcast
    }

    /** Four decimal parts 0-255 without leading zeros: the only numeric host form accepted. */
    private static boolean isCanonicalIpv4(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3 || (part.length() > 1 && part.startsWith("0"))
                    || Integer.parseInt(part) > 255) {
                return false;
            }
        }
        return true;
    }

    /** {@code host} as an address when it is an IP literal, null for a name (never resolved here). */
    private static InetAddress literalAddress(String host) {
        String bare = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
        boolean ipv4 = bare.matches("\\d{1,3}(\\.\\d{1,3}){3}");
        boolean ipv6 = bare.contains(":");
        if (!ipv4 && !ipv6) {
            return null;
        }
        try {
            return InetAddress.getByName(bare);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    private static ApiProblem invalid(String detail) {
        return new ApiProblem(ErrorCode.WEBHOOK_URL_INVALID, detail);
    }
}
