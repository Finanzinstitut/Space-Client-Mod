/*
 * Space Client's web services on one machine.
 *
 *   /friends/...   friends, messages, groups, friends' songs (worker/friends, unchanged)
 *   /badges/...    badge roster, presence, Twitch (what spaceclient-badges did)
 *   /proxy/...     lyrics and covers, cached (LRCLIB, NetEase, Deezer, iTunes)
 *   /health        is it up
 *   /tunnel/...    hosted worlds without a router (HTTP upgrade; players on TUNNEL_PORT)
 *   /emotes/...    who plays which emote, and the custom emotes (server/emotes, DATA_DIR/emotes)
 *   /admin/import-friends   one-time move of the Cloudflare D1 data (needs IMPORT_KEY)
 *
 * Settings come from the environment (install.sh writes them to
 * /etc/spaceclient-server.env):
 *   PORT (8443), DATA_DIR (/var/lib/spaceclient-server),
 *   TLS_CERT + TLS_KEY (HTTPS; without them plain HTTP, for a proxy in front),
 *   IMPORT_KEY, TWITCH_CLIENT_ID,
 *   PUBLIC_HOST (92-5-178-223.sslip.io), TUNNEL_PORT (25565).
 */
import { createServer as createHttp, ServerResponse } from "node:http";
import { createServer as createHttps } from "node:https";
import { readFileSync, mkdirSync, watchFile } from "node:fs";
import { timingSafeEqual } from "node:crypto";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";

import friendsWorker from "../../worker/friends/src/index.js";
import { openD1 } from "./d1.mjs";
import { badges } from "./badges.mjs";
import { proxy } from "./proxy.mjs";
import { tunnels } from "./tunnel.mjs";
import { emotes } from "./emotes.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const VERSION = "1.1.0";

export function createApp(options = {}) {
  const dataDir = options.dataDir || process.env.DATA_DIR || "/var/lib/spaceclient-server";
  mkdirSync(dataDir, { recursive: true });

  const friendsDb = openD1(join(dataDir, "friends.db"), join(here, "../../worker/friends/schema.sql"));
  const friendsEnv = { DB: friendsDb, ...(options.friendsEnv || {}) };
  const badge = badges({
    path: join(dataDir, "badges.db"),
    twitchClientId: options.twitchClientId ?? process.env.TWITCH_CLIENT_ID ?? "",
    fetchImpl: options.fetchImpl,
    waits: options.waits,
  });
  const cache = proxy({ path: join(dataDir, "cache.db"), fetchImpl: options.fetchImpl });
  const importKey = options.importKey ?? process.env.IMPORT_KEY ?? "";
  const tunnel = tunnels({
    identify: (token) => badge.identify(token),
    codeFor: (uuid) => badge.tunnelCode(uuid),
    publicHost: options.publicHost || process.env.PUBLIC_HOST || "92-5-178-223.sslip.io",
    publicPort: Number(options.tunnelPort || process.env.TUNNEL_PORT || 25565),
  });
  const emote = emotes({
    identify: (token) => badge.identify(token),
    dirs: [join(here, "../emotes"), join(dataDir, "emotes")],
  });
  const started = Date.now();

  async function handle(request, client) {
    const url = new URL(request.url);
    const path = url.pathname;

    if (path === "/" || path === "/health") {
      return Response.json({
        ok: true, service: "spaceclient-server", version: VERSION, twitch: badge.twitchReady,
        uptime: Math.round((Date.now() - started) / 1000), cache: cache.stats, worlds: tunnel.stats(), emotes: emote.stats(),
      });
    }
    if (path === "/friends" || path.startsWith("/friends/")) {
      const inner = new URL(request.url);
      inner.pathname = path.slice("/friends".length) || "/";
      return friendsWorker.fetch(new Request(inner, request), friendsEnv);
    }
    if (path.startsWith("/badges/")) return badge.fetch(request, path.slice("/badges".length));
    if (path.startsWith("/proxy/")) return cache.fetch(request, path.slice("/proxy".length), client);
    if (path.startsWith("/emotes/")) return emote.fetch(request, path.slice("/emotes".length), url);
    if (path === "/admin/import-friends" && request.method === "POST") {
      if (!importKey || !sameSecret(request.headers.get("Authorization") || "", "Bearer " + importKey)) {
        return Response.json({ ok: false, error: "wrong key" }, { status: 401 });
      }
      try {
        const counts = friendsDb.importDump(await request.text());
        return Response.json({ ok: true, imported: counts });
      } catch (error) {
        return Response.json({ ok: false, error: String(error.message || error) }, { status: 400 });
      }
    }
    return Response.json({ error: "Not found" }, { status: 404 });
  }

  return { handle, friendsDb, tunnel, badge };
}

function sameSecret(a, b) {
  const x = Buffer.from(a), y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}

/** Node's request and response, turned into fetch's and back. */
export function nodeHandler(app) {
  return async (incoming, outgoing) => {
    try {
      const chunks = [];
      for await (const chunk of incoming) chunks.push(chunk);
      const body = chunks.length ? Buffer.concat(chunks) : undefined;
      const headers = new Headers();
      for (const [key, value] of Object.entries(incoming.headers)) {
        if (Array.isArray(value)) value.forEach((v) => headers.append(key, v));
        else if (value !== undefined) headers.set(key, value);
      }
      const request = new Request("http://local" + incoming.url, {
        method: incoming.method,
        headers,
        body: incoming.method === "GET" || incoming.method === "HEAD" ? undefined : body,
      });
      const answer = await app.handle(request, incoming.socket.remoteAddress || "");
      const out = {};
      answer.headers.forEach((value, key) => { out[key] = value; });
      outgoing.writeHead(answer.status, out);
      outgoing.end(answer.body ? Buffer.from(await answer.arrayBuffer()) : undefined);
    } catch (error) {
      console.error("request failed", error);
      if (!outgoing.headersSent) outgoing.writeHead(500, { "content-type": "application/json" });
      outgoing.end(JSON.stringify({ ok: false, error: "server error" }));
    }
  };
}

/**
 * Upgrade requests: the world tunnel's own, and everything else answered as an
 * ordinary request. Java's HTTP client asks for an "h2c" upgrade on plain HTTP,
 * and once an upgrade listener exists Node hands those here instead of to the
 * request handler.
 */
export function upgradeHandler(app, handler) {
  return (request, socket, head) => {
    if ((request.headers.upgrade || "").toLowerCase() === "spaceclient-tunnel") {
      return app.tunnel.upgrade(request, socket, head);
    }
    if (head && head.length) socket.unshift(head);
    const response = new ServerResponse(request);
    response.shouldKeepAlive = false;
    response.assignSocket(socket);
    response.on("finish", () => socket.end());
    handler(request, response);
  };
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const app = createApp();
  const port = Number(process.env.PORT || 8443);
  const handler = nodeHandler(app);
  const cert = process.env.TLS_CERT, key = process.env.TLS_KEY;

  let server;
  if (cert && key) {
    server = createHttps({ cert: readFileSync(cert), key: readFileSync(key) }, handler);
    // A renewed certificate is picked up without a restart
    const reload = () => {
      try {
        server.setSecureContext({ cert: readFileSync(cert), key: readFileSync(key) });
        console.log("certificate reloaded");
      } catch (error) { console.error("certificate reload failed", error.message); }
    };
    watchFile(cert, { interval: 60_000 }, reload);
  } else {
    server = createHttp(handler);
  }
  server.on("upgrade", upgradeHandler(app, handler));
  app.tunnel.listen(undefined, () => console.log(`hosted worlds on port ${process.env.TUNNEL_PORT || 25565}`));
  server.keepAliveTimeout = 65_000;
  server.requestTimeout = 60_000;
  server.listen(port, () => console.log(`spaceclient-server ${VERSION} on ${cert ? "https" : "http"}://0.0.0.0:${port}`));
}
