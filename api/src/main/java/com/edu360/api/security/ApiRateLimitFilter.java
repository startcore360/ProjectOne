package com.edu360.api.security;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.edu360.api.config.PlatformPrincipal;
import com.edu360.api.config.TenantPrincipal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * WHAT: A general request limit for every API call (SEC-V4-12, D5 "429 RATE_LIMITED with retryAfterSeconds").
 * A signed-in caller is counted per user account; a caller with no valid token is counted per network address.
 * Writes (POST/PUT/PATCH/DELETE) have a lower limit than reads. Over the limit the caller gets 429 with a
 * Retry-After header and {@code retryAfterSeconds} in the body.
 *
 * HOW: A fixed one-window counter per key, kept in memory. Expired counters are removed every minute, and the
 * map has a hard size cap so a flood of new addresses cannot grow it without bound.
 *
 * WHY in memory and not in Postgres like {@link RateLimitService}: this check runs on every request, so a
 * database round trip here would turn a request flood into a database flood. The trade-off is that each API
 * instance counts on its own; with several instances, move the counters to Redis (OPEN_ITEMS_AND_DECISIONS).
 * The numbers come from configuration because OD-77 (the real limits) is still open.
 *
 * WHY the client IP is resolved here instead of server.forward-headers-strategy: that setting also makes Tomcat
 * trust X-Forwarded-Host, which would change getServerName() - and the tenant is chosen from the host name. Here
 * only X-Forwarded-For is read, and only when the direct peer is a loopback/private proxy.
 */
public class ApiRateLimitFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(ApiRateLimitFilter.class);

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
    /** System traffic that is signed by its sender or long-lived, never limited here. */
    private static final String[] EXCLUDED_PREFIXES = {
            "/api/ws", "/v1/ws", "/api/webhooks/", "/v1/webhooks/",
            "/internal/", "/v1/internal/", "/api/auth/internal/", "/v1/auth/internal/", "/api/v1/auth/internal/"
    };
    private static final String MESSAGE =
            "Too many requests in a short time. Wait a moment and try again. "
            + "If this keeps happening, contact your institution Admin.";

    /** Limits per window. Reads and writes are counted separately. */
    public record Limits(boolean enabled, int windowSeconds, int userReads, int userWrites,
            int anonymousReads, int anonymousWrites, int maxTrackedKeys) {
    }

    private static final class Window {
        final long startMillis;
        int count;

        Window(long startMillis) {
            this.startMillis = startMillis;
        }
    }

    private final Limits limits;
    private final LongSupplier clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong lastFullWarning = new AtomicLong();

    public ApiRateLimitFilter(Limits limits) {
        this(limits, System::currentTimeMillis);
    }

    ApiRateLimitFilter(Limits limits, LongSupplier clock) {
        this.limits = limits;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!limits.enabled() || "OPTIONS".equals(request.getMethod())) return true;
        String path = request.getRequestURI();
        if (path == null || !(path.startsWith("/api/") || path.startsWith("/v1/"))) return true;
        for (String prefix : EXCLUDED_PREFIXES) {
            if (path.startsWith(prefix)) return true;
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        boolean write = WRITE_METHODS.contains(request.getMethod());
        String user = signedInUser();
        int limit;
        String key;
        if (user != null) {
            limit = write ? limits.userWrites() : limits.userReads();
            key = "U|" + (write ? "W|" : "R|") + user;
        } else {
            limit = write ? limits.anonymousWrites() : limits.anonymousReads();
            key = "A|" + (write ? "W|" : "R|") + clientIp(request);
        }

        long retryAfter = consume(key, limit);
        if (retryAfter > 0) {
            reject(request, response, retryAfter);
            return;
        }
        filterChain.doFilter(request, response);
    }

    /** Counts one request; returns 0 when allowed, otherwise the seconds until the window resets. */
    long consume(String key, int limit) {
        long now = clock.getAsLong();
        long windowMillis = limits.windowSeconds() * 1000L;
        if (!windows.containsKey(key) && windows.size() >= limits.maxTrackedKeys()) {
            removeExpired();
            if (windows.size() >= limits.maxTrackedKeys()) {
                // Fail open for new keys: blocking every new caller would lock real users out. A flood this
                // wide is a distributed attack and must be stopped at the edge (Cloudflare / proxy).
                warnFull();
                return 0;
            }
        }
        Window window = windows.compute(key, (k, w) -> {
            Window current = (w == null || now - w.startMillis >= windowMillis) ? new Window(now) : w;
            current.count++;
            return current;
        });
        if (window.count <= limit) return 0;
        long remainingMillis = window.startMillis + windowMillis - now;
        return Math.max(1, (remainingMillis + 999) / 1000);
    }

    @Scheduled(fixedDelay = 60_000)
    public void removeExpired() {
        long cutoff = clock.getAsLong() - limits.windowSeconds() * 1000L;
        windows.values().removeIf(w -> w.startMillis <= cutoff);
    }

    int trackedKeys() {
        return windows.size();
    }

    private void warnFull() {
        long now = clock.getAsLong();
        long last = lastFullWarning.get();
        if (now - last > 60_000 && lastFullWarning.compareAndSet(last, now)) {
            log.warn("API rate-limit table is full ({} keys); new callers are not being limited", windows.size());
        }
    }

    private static String signedInUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) return null;
        return switch (auth.getPrincipal()) {
            case TenantPrincipal t -> "T|" + t.tenantId() + "|" + t.userAccountId();
            case PlatformPrincipal p -> "P|" + p.platformUserId();
            case null -> null;
            default -> "O|" + auth.getName();
        };
    }

    private static void reject(HttpServletRequest request, HttpServletResponse response, long retryAfter)
            throws IOException {
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(retryAfter));
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"timestamp\":\"" + java.time.LocalDateTime.now() + "\","
                + "\"status\":429,\"code\":\"RATE_LIMITED\","
                + "\"error\":\"" + MESSAGE + "\",\"message\":\"" + MESSAGE + "\","
                + "\"retryable\":true,\"retryAfterSeconds\":" + retryAfter + ","
                + "\"path\":\"" + jsonEscape(request.getRequestURI()) + "\"}");
    }

    /**
     * The real caller address. X-Forwarded-For is trusted only when the direct peer is a loopback or private
     * proxy (Vite, cloudflared, nginx on the same network); then the right-most address that is not itself a
     * private proxy is the caller. A public client cannot fake its address this way, because its own
     * connection is never from a trusted peer.
     */
    public static String clientIp(HttpServletRequest request) {
        String peer = request.getRemoteAddr();
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank() || !isTrustedProxy(peer)) return peer == null ? "unknown" : peer;
        String[] hops = forwarded.split(",");
        String candidate = peer;
        for (int i = hops.length - 1; i >= 0; i--) {
            String hop = hops[i].trim();
            if (!looksLikeIp(hop)) break;
            candidate = hop;
            if (!isTrustedProxy(hop)) break;
        }
        return candidate;
    }

    static boolean isTrustedProxy(String address) {
        if (!looksLikeIp(address)) return false;
        try {
            InetAddress ip = InetAddress.getByName(address);
            if (ip.isLoopbackAddress() || ip.isSiteLocalAddress() || ip.isLinkLocalAddress()) return true;
            byte[] b = ip.getAddress();
            return b.length == 16 && (b[0] & 0xFE) == 0xFC; // IPv6 unique-local fc00::/7
        } catch (UnknownHostException e) {
            return false;
        }
    }

    /** Only IP literals, so InetAddress never does a DNS lookup on a header value. */
    private static boolean looksLikeIp(String value) {
        if (value == null || value.isEmpty() || value.length() > 45) return false;
        boolean colon = value.indexOf(':') >= 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean ok = Character.isDigit(c) || c == '.' || c == ':'
                    || (colon && ((c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F')));
            if (!ok) return false;
        }
        return true;
    }

    private static String jsonEscape(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        return out.toString();
    }
}
