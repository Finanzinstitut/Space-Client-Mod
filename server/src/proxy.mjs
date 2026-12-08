import { DatabaseSync } from "node:sqlite";

/**
 * GET /proxy/<host>/<path>?<query>: the same request to <host>, answered from
 * a cache when it was asked before.
 *
 * For the lookups behind Now Playing: lyrics (LRCLIB, NetEase) and covers
 * (Deezer, iTunes). Each song is fetched from them once and then served from
 * here, for everybody - which is what makes the second time instant and keeps
 * LRCLIB's limits and bad moments away from the players.
 *
 * Only these hosts, only GET, so it is not an open proxy.
 */

const HOSTS = {
  "lrclib.net": { ok: 30 * DAY(), headers: { "User-Agent": "SpaceClient-Server (https://github.com/Finanzinstitut/Space-Client-Mod)" } },
  "music.163.com": { ok: 30 * DAY(), headers: { "User-Agent": "Mozilla/5.0 (SpaceClient)", Referer: "https://music.163.com/" } },
  "api.deezer.com": { ok: 14 * DAY(), headers: {} },
  "itunes.apple.com": { ok: 14 * DAY(), headers: {} },
};

/** A miss ("no lyrics for this") is kept for a day: somebody may add them. */
const MISS_MS = DAY();
const MAX_BODY = 2 * 1024 * 1024;

function DAY() { return 24 * 60 * 60 * 1000; }

export function proxy({ path, fetchImpl = fetch, perMinute = 240 }) {
  const db = new DatabaseSync(path);
  db.exec("PRAGMA journal_mode = WAL; PRAGMA synchronous = NORMAL; PRAGMA busy_timeout = 5000;");
  db.exec(`CREATE TABLE IF NOT EXISTS cache (key TEXT PRIMARY KEY, status INTEGER NOT NULL,
             type TEXT, server TEXT, body BLOB, expires INTEGER NOT NULL)`);

  const read = db.prepare("SELECT status, type, server, body FROM cache WHERE key = ? AND expires > ?");
  const write = db.prepare("INSERT INTO cache (key, status, type, server, body, expires) VALUES (?, ?, ?, ?, ?, ?) " +
    "ON CONFLICT(key) DO UPDATE SET status = excluded.status, type = excluded.type, server = excluded.server, " +
    "body = excluded.body, expires = excluded.expires");

  /** Requests in flight, so twenty players asking for a new song cost one upstream call. */
  const inflight = new Map();
  const buckets = new Map();

  const stats = { hits: 0, misses: 0 };

  setInterval(() => {
    db.prepare("DELETE FROM cache WHERE expires < ?").run(Date.now());
    buckets.clear();
  }, 60 * 60 * 1000).unref();

  function allowed(client) {
    const now = Date.now();
    const bucket = buckets.get(client) || { tokens: perMinute, at: now };
    bucket.tokens = Math.min(perMinute, bucket.tokens + ((now - bucket.at) / 60_000) * perMinute);
    bucket.at = now;
    if (bucket.tokens < 1) { buckets.set(client, bucket); return false; }
    bucket.tokens -= 1;
    buckets.set(client, bucket);
    return true;
  }

  async function upstream(host, target) {
    const rules = HOSTS[host];
    const answer = await fetchImpl(target, { headers: rules.headers, redirect: "follow" });
    const buffer = Buffer.from(await answer.arrayBuffer());
    const entry = {
      status: answer.status,
      type: answer.headers.get("content-type") || "application/json",
      server: answer.headers.get("server") || "",
      body: buffer.length > MAX_BODY ? buffer.subarray(0, 0) : buffer,
    };
    const keep = answer.status === 200 && buffer.length <= MAX_BODY ? rules.ok
      : answer.status === 404 ? MISS_MS : 0;
    if (keep) write.run(target, entry.status, entry.type, entry.server, entry.body, Date.now() + keep);
    return entry;
  }

  return {
    stats,
    async fetch(request, path, client) {
      if (request.method !== "GET") return new Response("only GET", { status: 405 });
      const rest = path.replace(/^\/+/, "");
      const slash = rest.indexOf("/");
      const host = slash < 0 ? rest : rest.slice(0, slash);
      if (!HOSTS[host]) return new Response("host not allowed", { status: 403 });
      if (!allowed(client)) return new Response("slow down", { status: 429 });

      const query = new URL(request.url).search;
      const target = "https://" + host + (slash < 0 ? "/" : rest.slice(slash)) + query;

      let entry = read.get(target, Date.now());
      if (entry) {
        stats.hits++;
      } else {
        stats.misses++;
        let pending = inflight.get(target);
        if (!pending) {
          pending = upstream(host, target).finally(() => inflight.delete(target));
          inflight.set(target, pending);
        }
        try {
          entry = await pending;
        } catch {
          return new Response("upstream could not be reached", { status: 502 });
        }
      }

      const headers = { "content-type": entry.type || "application/json" };
      // The mod reads "server: cloudflare" on a 403/5xx as LRCLIB being busy
      if (entry.server) headers["x-upstream-server"] = entry.server;
      if (entry.server && entry.status !== 200) headers.server = entry.server;
      return new Response(entry.status === 204 || entry.status === 304 ? null : entry.body,
        { status: entry.status, headers });
    },
  };
}
