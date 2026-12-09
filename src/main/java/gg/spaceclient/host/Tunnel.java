package gg.spaceclient.host;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import gg.spaceclient.SpaceClient;
import gg.spaceclient.net.Backend;
import gg.spaceclient.net.SpaceApi;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * A hosted world reachable without the router: through Space Client's server.
 *
 * The game keeps one connection open to the server (the control line). When
 * a player connects to the world's address there, the server says "open
 * <id>", and this opens a second connection for that player and joins it to
 * the world on 127.0.0.1. Everything only ever connects outwards from here, so
 * there is nothing to open in a router.
 *
 * The server knows who hosts from the same Mojang-checked session token the
 * badges use; the Mojang login of each joining player still happens in the
 * world itself, as on any server.
 */
public final class Tunnel {

    private static final int CONNECT_MS = 6_000;

    private static volatile boolean running = false;
    private static volatile Socket control;
    private static volatile int localPort;
    private static volatile String address = "";
    private static final Set<Socket> streams = ConcurrentHashMap.newKeySet();

    private Tunnel() {}

    public static String address() { return address; }

    public static boolean running() { return running; }

    /**
     * Opens the tunnel for a world listening on the given local port.
     * Blocks until the server gave an address or refused; call off the game thread.
     *
     * @param onAddress told again after a reconnect, should the address change
     * @return the address friends type, or an empty string with the reason in the exception
     */
    public static String open(int port, Consumer<String> onAddress, Consumer<String> onLost) throws IOException {
        close();
        if (!Backend.up()) throw new IOException("the Space Client server is not reachable");
        String token = SpaceApi.tokenForStreaming();
        if (token.isEmpty()) throw new IOException("not signed in: " + SpaceApi.status());

        localPort = port;
        Socket socket = upgrade("/tunnel/control", token);
        // The server pings every 20 s: silence this long means the line is dead
        socket.setSoTimeout(70_000);
        InputStream in = socket.getInputStream();
        JsonObject hello = JsonParser.parseString(readLine(in)).getAsJsonObject();
        if (!hello.has("address")) throw new IOException("the server gave no address");

        control = socket;
        running = true;
        address = hello.get("address").getAsString();

        Thread reader = new Thread(() -> listen(socket, in, onAddress, onLost), "spaceclient-tunnel");
        reader.setDaemon(true);
        reader.start();
        return address;
    }

    /** Reads the control line until it ends; reconnects while the world is still hosted. */
    private static void listen(Socket socket, InputStream in, Consumer<String> onAddress, Consumer<String> onLost) {
        try {
            OutputStream out = socket.getOutputStream();
            for (;;) {
                String line = readLine(in);
                JsonObject message = JsonParser.parseString(line).getAsJsonObject();
                if (message.has("open")) {
                    String id = message.get("open").getAsString();
                    if (id.matches("[a-f0-9]{32}")) join(id);
                } else if (message.has("ping")) {
                    synchronized (out) {
                        out.write("{\"pong\":1}\n".getBytes(StandardCharsets.UTF_8));
                        out.flush();
                    }
                }
            }
        } catch (Throwable t) {
            if (!running || socket != control) return; // closed on purpose
            SpaceClient.LOGGER.info("World tunnel dropped ({}), reconnecting", t.toString());
        }

        // The line dropped while hosting: the server restarted, the network
        // blinked. Try again for a while; players already in keep their own
        // connections.
        for (int attempt = 0; running && attempt < 30; attempt++) {
            try {
                Thread.sleep(Math.min(30_000, 2_000L * (attempt + 1)));
                if (!running) return;
                String token = SpaceApi.tokenForStreaming();
                if (token.isEmpty()) continue;
                Socket again = upgrade("/tunnel/control", token);
                again.setSoTimeout(70_000);
                InputStream againIn = again.getInputStream();
                JsonObject hello = JsonParser.parseString(readLine(againIn)).getAsJsonObject();
                if (!hello.has("address")) { again.close(); continue; }
                control = again;
                address = hello.get("address").getAsString();
                onAddress.accept(address);
                listen(again, againIn, onAddress, onLost);
                return;
            } catch (Throwable ignored) {
                // next attempt
            }
        }
        if (running) {
            running = false;
            address = "";
            onLost.accept("the connection to the Space Client server was lost");
        }
    }

    /** One player: a fresh connection to the server for them, joined to the world. */
    private static void join(String id) {
        Thread worker = new Thread(() -> {
            Socket remote = null, local = null;
            try {
                remote = upgrade("/tunnel/stream/" + id, null);
                local = new Socket();
                local.connect(new InetSocketAddress("127.0.0.1", localPort), CONNECT_MS);
                local.setTcpNoDelay(true);
                streams.add(remote);
                streams.add(local);
                Socket a = remote, b = local;
                Thread back = new Thread(() -> pipe(b, a), "spaceclient-tunnel-out");
                back.setDaemon(true);
                back.start();
                pipe(a, b);
            } catch (Throwable t) {
                SpaceClient.LOGGER.debug("tunnel stream {} failed: {}", id, t.toString());
                quietClose(remote);
                quietClose(local);
            }
        }, "spaceclient-tunnel-in");
        worker.setDaemon(true);
        worker.start();
    }

    private static void pipe(Socket from, Socket to) {
        byte[] buffer = new byte[16 * 1024];
        try (InputStream in = from.getInputStream(); OutputStream out = to.getOutputStream()) {
            int n;
            while ((n = in.read(buffer)) >= 0) {
                out.write(buffer, 0, n);
                out.flush();
            }
        } catch (IOException ignored) {
            // one side went away
        } finally {
            quietClose(from);
            quietClose(to);
            streams.remove(from);
            streams.remove(to);
        }
    }

    /** Ends hosting through the server: the control line and every player's stream. */
    public static void close() {
        running = false;
        address = "";
        quietClose(control);
        control = null;
        for (Socket s : streams) quietClose(s);
        streams.clear();
    }

    // ---------------------------------------------------------------- plumbing

    /**
     * Connects to the server and switches the connection to a raw tunnel with
     * an HTTP upgrade, so it shares the HTTPS port and certificate.
     */
    private static Socket upgrade(String path, String token) throws IOException {
        URI base = URI.create(Backend.SERVER);
        boolean tls = "https".equalsIgnoreCase(base.getScheme());
        String host = base.getHost();
        int port = base.getPort() > 0 ? base.getPort() : (tls ? 443 : 80);

        Socket socket;
        if (tls) {
            SSLSocket ssl = (SSLSocket) SSLSocketFactory.getDefault().createSocket();
            SSLParameters params = ssl.getSSLParameters();
            params.setEndpointIdentificationAlgorithm("HTTPS"); // check the name, not just the chain
            ssl.setSSLParameters(params);
            ssl.connect(new InetSocketAddress(host, port), CONNECT_MS);
            ssl.startHandshake();
            socket = ssl;
        } else {
            socket = new Socket();
            socket.connect(new InetSocketAddress(host, port), CONNECT_MS);
        }
        socket.setTcpNoDelay(true);
        socket.setKeepAlive(true);

        String request = "GET " + path + " HTTP/1.1\r\n"
                + "Host: " + host + "\r\n"
                + "Upgrade: spaceclient-tunnel\r\n"
                + "Connection: Upgrade\r\n"
                + (token == null ? "" : "Authorization: Bearer " + token + "\r\n")
                + "\r\n";
        socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
        socket.getOutputStream().flush();

        // Status line and headers, byte by byte so nothing after them is eaten
        socket.setSoTimeout(CONNECT_MS * 2);
        InputStream in = socket.getInputStream();
        String status = readLine(in);
        while (!readLine(in).isEmpty()) { /* headers */ }
        socket.setSoTimeout(0);
        if (!status.contains(" 101 ")) {
            socket.close();
            throw new IOException("the server refused the tunnel: " + status.trim());
        }
        return socket;
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        for (;;) {
            int b = in.read();
            if (b < 0) throw new IOException("connection closed");
            if (b == '\n') break;
            if (b != '\r') line.write(b);
            if (line.size() > 8192) throw new IOException("line too long");
        }
        return line.toString(StandardCharsets.UTF_8);
    }

    private static void quietClose(Socket socket) {
        if (socket == null) return;
        try { socket.close(); } catch (IOException ignored) {}
    }
}
