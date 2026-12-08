package gg.spaceclient.net;

import gg.spaceclient.SpaceClient;

import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.UnresolvedAddressException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import javax.net.ssl.SSLException;

/**
 * Where the web services are: Space Client's own server first, the old
 * Cloudflare workers and the lyrics/cover sites directly when it cannot be
 * reached.
 *
 * The server (server/ in this repository) does what the workers did - friends,
 * badges, Twitch - and keeps every lyrics and cover lookup it made, so a song
 * somebody already played comes back at once.
 *
 * "Cannot be reached" means no connection: refused, timed out, a certificate
 * it does not trust. Then the server is left alone for a few minutes and the
 * old addresses are used. An answer from the server, even an error, is the
 * server's answer and is not second-guessed.
 *
 * The address can be changed without a new build: -Dspaceclient.server=...
 * (empty switches the server off).
 */
public final class Backend {

    public static final String SERVER = System.getProperty(
            "spaceclient.server", "https://92-5-178-223.sslip.io:8443").replaceAll("/+$", "");

    static final String LEGACY_FRIENDS = "https://spaceclient-friends.spaceclient-finanzinstitut.workers.dev";
    static final String LEGACY_BADGES = "https://spaceclient-badges.spaceclient-finanzinstitut.workers.dev";

    private static final long PAUSE_MS = 5 * 60_000;

    private static volatile long downUntil = 0;
    private static volatile String state = "not checked yet";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private Backend() {}

    public static boolean up() {
        return !SERVER.isEmpty() && System.currentTimeMillis() >= downUntil;
    }

    /** For the diagnostics page. */
    public static String state() { return SERVER.isEmpty() ? "off" : state; }

    public static String friends() { return up() ? SERVER + "/friends" : LEGACY_FRIENDS; }

    public static String badges() { return up() ? SERVER + "/badges" : LEGACY_BADGES; }

    /**
     * Called with whatever a request to friends() or badges() threw: when it
     * was the server not being there, the next request goes the old way.
     */
    public static void failed(Throwable t) {
        if (up() && unreachable(t)) markDown(t);
    }

    /** A first look at startup, so the first song or friends poll does not wait on a dead server. */
    public static void check() {
        if (SERVER.isEmpty()) return;
        CompletableFuture.runAsync(() -> {
            try {
                HttpResponse<String> answer = HTTP.send(HttpRequest.newBuilder(URI.create(SERVER + "/health"))
                        .timeout(Duration.ofSeconds(6)).GET().build(), HttpResponse.BodyHandlers.ofString());
                if (answer.statusCode() == 200) {
                    downUntil = 0;
                    state = "ok";
                } else {
                    markDown(new java.io.IOException("health " + answer.statusCode()));
                }
            } catch (Throwable t) {
                markDown(t);
            }
        });
    }

    /**
     * A GET to one of the lyrics or cover sites, through the server's cache
     * when it is there: https://lrclib.net/api/get?... is asked as
     * SERVER/proxy/lrclib.net/api/get?..., and asked directly if the server
     * cannot be reached.
     */
    public static <T> HttpResponse<T> cachedGet(HttpClient client, String url,
                                                Function<URI, HttpRequest> request,
                                                HttpResponse.BodyHandler<T> body) throws Exception {
        if (up() && url.startsWith("https://")) {
            try {
                return client.send(request.apply(URI.create(SERVER + "/proxy/" + url.substring("https://".length()))), body);
            } catch (Throwable t) {
                if (!unreachable(t)) throw t;
                markDown(t);
            }
        }
        return client.send(request.apply(URI.create(url)), body);
    }

    private static void markDown(Throwable t) {
        downUntil = System.currentTimeMillis() + PAUSE_MS;
        String why = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
        if (!why.equals(state)) SpaceClient.LOGGER.info("Space Client server not reachable ({}), using the old addresses for a while", why);
        state = why;
    }

    private static boolean unreachable(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause() == c ? null : c.getCause()) {
            if (c instanceof ConnectException || c instanceof HttpConnectTimeoutException
                    || c instanceof UnknownHostException || c instanceof UnresolvedAddressException
                    || c instanceof SSLException || c instanceof java.nio.channels.ClosedChannelException) {
                return true;
            }
        }
        return false;
    }
}
