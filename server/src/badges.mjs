import { DatabaseSync } from "node:sqlite";
import { randomBytes } from "node:crypto";

/**
 * What the spaceclient-badges worker did, rebuilt from the calls the mod makes
 * (net/SpaceApi.java, net/Twitch.java) - that worker's source is in no
 * repository:
 *
 *   POST   /np/session          X-Space-Name + X-Space-Server -> {token, expiresIn}
 *   POST   /register            Bearer: this account runs Space Client
 *   POST   /presence            Bearer: in a world right now (15 minutes)
 *   DELETE /presence            Bearer: left
 *   GET    /users               {users: [uuid...], count}: who gets the badge
 *   POST   /stream/twitch/start Bearer: Twitch device code
 *   POST   /stream/twitch/poll  Bearer: {pending} | {login} | {error}
 *   GET    /stream/twitch       Bearer: {followers, lastFollower, login}
 *   POST   /stream/twitch/unlink
 *
 * Identity is the same as in the friends worker: the game proves itself to
 * Mojang with joinServer, this asks Mojang's hasJoined, and hands back a token.
 */

const TOKEN_SECONDS = 3600;
const PRESENCE_MS = 15 * 60 * 1000;
const ROSTER_CACHE_MS = 20_000;
const HANDSHAKE_WAITS_MS = [300, 700, 1500];

const SCHEMA = `
CREATE TABLE IF NOT EXISTS tokens (token TEXT PRIMARY KEY, uuid TEXT NOT NULL, name TEXT NOT NULL, expires INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS users (uuid TEXT PRIMARY KEY, name TEXT NOT NULL, version TEXT, registered INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS presence (uuid TEXT PRIMARY KEY, until INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS tunnels (uuid TEXT PRIMARY KEY, code TEXT NOT NULL UNIQUE);
CREATE TABLE IF NOT EXISTS twitch (uuid TEXT PRIMARY KEY, device_code TEXT, access TEXT, refresh TEXT,
                                   user_id TEXT, login TEXT, updated INTEGER NOT NULL);
`;

export function badges({ path, twitchClientId = "", fetchImpl = fetch, waits = HANDSHAKE_WAITS_MS }) {
  const db = new DatabaseSync(path);
  db.exec("PRAGMA journal_mode = WAL; PRAGMA synchronous = NORMAL; PRAGMA busy_timeout = 5000;");
  db.exec(SCHEMA);

  let roster = null;
  let rosterAt = 0;

  const who = (request) => {
    const header = request.headers.get("Authorization") || "";
    const token = header.startsWith("Bearer ") ? header.slice(7) : "";
    if (!token) return null;
    return db.prepare("SELECT uuid, name FROM tokens WHERE token = ? AND expires > ?").get(token, Date.now()) || null;
  };

  async function session(request) {
    const name = request.headers.get("X-Space-Name") || "";
    const serverId = request.headers.get("X-Space-Server") || "";
    if (!/^[A-Za-z0-9_]{1,16}$/.test(name)) return fail("that is not a name");
    if (!/^[0-9a-f]{1,64}$/i.test(serverId)) return fail("that is not a handshake");

    const verified = await hasJoined(name, serverId);
    if (!verified.uuid) return fail(`Mojang did not confirm that handshake (${verified.why})`, 403);

    const token = randomBytes(32).toString("hex");
    db.prepare("INSERT INTO tokens (token, uuid, name, expires) VALUES (?, ?, ?, ?)")
      .run(token, verified.uuid, verified.name, Date.now() + TOKEN_SECONDS * 1000);
    db.prepare("DELETE FROM tokens WHERE expires < ?").run(Date.now());
    return json({ ok: true, token, uuid: verified.uuid, name: verified.name, expiresIn: TOKEN_SECONDS });
  }

  async function hasJoined(name, serverId) {
    const url = "https://sessionserver.mojang.com/session/minecraft/hasJoined"
      + `?username=${encodeURIComponent(name)}&serverId=${encodeURIComponent(serverId)}`;
    let why = "no answer";
    for (let attempt = 0; attempt <= waits.length; attempt++) {
      let retry = true;
      try {
        const answer = await fetchImpl(url);
        if (answer.status === 200) {
          const body = await answer.json();
          if (body && body.id && body.name) return { uuid: dashed(body.id), name: body.name };
          why = "Mojang answered without a profile";
        } else {
          why = `Mojang answered ${answer.status}`;
          retry = answer.status === 204 || answer.status === 429 || answer.status >= 500;
        }
      } catch {
        why = "Mojang could not be reached";
      }
      if (!retry || attempt === waits.length) break;
      await new Promise((done) => setTimeout(done, waits[attempt]));
    }
    return { uuid: "", why };
  }

  async function register(request, me) {
    let version = "";
    try { version = String((await request.json()).version || "").slice(0, 40); } catch {}
    db.prepare("INSERT INTO users (uuid, name, version, registered) VALUES (?, ?, ?, ?) " +
               "ON CONFLICT(uuid) DO UPDATE SET name = excluded.name, version = excluded.version, registered = excluded.registered")
      .run(me.uuid, me.name, version, Date.now());
    return json({ ok: true });
  }

  function presence(method, me) {
    if (method === "DELETE") {
      db.prepare("DELETE FROM presence WHERE uuid = ?").run(me.uuid);
    } else {
      db.prepare("INSERT INTO presence (uuid, until) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET until = excluded.until")
        .run(me.uuid, Date.now() + PRESENCE_MS);
    }
    roster = null;
    return json({ ok: true });
  }

  /** Everyone playing with Space Client right now; the same answer for every client. */
  function users() {
    const now = Date.now();
    if (!roster || now - rosterAt > ROSTER_CACHE_MS) {
      db.prepare("DELETE FROM presence WHERE until < ?").run(now);
      roster = db.prepare("SELECT uuid FROM presence").all().map((row) => row.uuid);
      rosterAt = now;
    }
    return json({ users: roster, count: roster.length });
  }

  // ---------------------------------------------------------------- Twitch

  async function twitchForm(url, fields) {
    const answer = await fetchImpl(url, {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams(fields).toString(),
    });
    let body = {};
    try { body = await answer.json(); } catch {}
    return { status: answer.status, body };
  }

  async function helix(path, access) {
    const answer = await fetchImpl("https://api.twitch.tv/helix" + path, {
      headers: { "Client-Id": twitchClientId, Authorization: "Bearer " + access },
    });
    let body = {};
    try { body = await answer.json(); } catch {}
    return { status: answer.status, body };
  }

  async function twitchStart(me) {
    const { status, body } = await twitchForm("https://id.twitch.tv/oauth2/device",
      { client_id: twitchClientId, scopes: "moderator:read:followers" });
    if (status !== 200 || !body.device_code) return json({ error: "Twitch did not hand out a code" });
    db.prepare("INSERT INTO twitch (uuid, device_code, updated) VALUES (?, ?, ?) " +
               "ON CONFLICT(uuid) DO UPDATE SET device_code = excluded.device_code, updated = excluded.updated")
      .run(me.uuid, body.device_code, Date.now());
    return json({ user_code: body.user_code, verification_uri: body.verification_uri });
  }

  async function twitchPoll(me) {
    const row = db.prepare("SELECT device_code FROM twitch WHERE uuid = ?").get(me.uuid);
    if (!row || !row.device_code) return json({ error: "start linking first" });
    const { status, body } = await twitchForm("https://id.twitch.tv/oauth2/token", {
      client_id: twitchClientId,
      scopes: "moderator:read:followers",
      device_code: row.device_code,
      grant_type: "urn:ietf:params:oauth:grant-type:device_code",
    });
    if (status !== 200) {
      const message = String(body.message || "");
      if (message.includes("authorization_pending") || message.includes("slow_down")) return json({ pending: true });
      return json({ error: message.includes("expired") ? "the code ran out - try again" : "Twitch refused the link" });
    }
    const user = await helix("/users", body.access_token);
    const me2 = user.body.data && user.body.data[0];
    if (!me2) return json({ error: "Twitch did not say who you are" });
    db.prepare("UPDATE twitch SET device_code = NULL, access = ?, refresh = ?, user_id = ?, login = ?, updated = ? WHERE uuid = ?")
      .run(body.access_token, body.refresh_token || "", me2.id, me2.login, Date.now(), me.uuid);
    return json({ login: me2.login });
  }

  async function twitchStatus(me) {
    const row = db.prepare("SELECT access, refresh, user_id, login FROM twitch WHERE uuid = ? AND access IS NOT NULL").get(me.uuid);
    if (!row) return json({ error: "not linked" });

    const ask = (access) => helix(`/channels/followers?broadcaster_id=${encodeURIComponent(row.user_id)}&first=1`, access);
    let answer = await ask(row.access);
    if (answer.status === 401 && row.refresh) {
      const renewed = await twitchForm("https://id.twitch.tv/oauth2/token",
        { client_id: twitchClientId, grant_type: "refresh_token", refresh_token: row.refresh });
      if (renewed.status === 200 && renewed.body.access_token) {
        db.prepare("UPDATE twitch SET access = ?, refresh = ?, updated = ? WHERE uuid = ?")
          .run(renewed.body.access_token, renewed.body.refresh_token || row.refresh, Date.now(), me.uuid);
        answer = await ask(renewed.body.access_token);
      }
    }
    if (answer.status === 401) return json({ error: "Twitch link expired - relink" });
    if (answer.status !== 200) return json({ error: `Twitch answered ${answer.status}` });
    const latest = answer.body.data && answer.body.data[0];
    return json({ followers: answer.body.total || 0, lastFollower: latest ? latest.user_name : "", login: row.login });
  }

  return {
    twitchReady: Boolean(twitchClientId),
    /** Who a session token belongs to, for the world tunnel. */
    identify(token) {
      if (!token) return null;
      return db.prepare("SELECT uuid, name FROM tokens WHERE token = ? AND expires > ?").get(token, Date.now()) || null;
    },
    /** The short code a player's hosted world is reached under; the same every time. */
    tunnelCode(uuid) {
      const row = db.prepare("SELECT code FROM tunnels WHERE uuid = ?").get(uuid);
      if (row) return row.code;
      const letters = "abcdefghjkmnpqrstuvwxyz23456789";
      for (;;) {
        const code = Array.from(randomBytes(6), (b) => letters[b % letters.length]).join("");
        try {
          db.prepare("INSERT INTO tunnels (uuid, code) VALUES (?, ?)").run(uuid, code);
          return code;
        } catch { /* taken, draw again */ }
      }
    },
    async fetch(request, path) {
      const method = request.method;
      if (path === "/np/session" && method === "POST") return session(request);
      if (path === "/users" && method === "GET") return users();

      const me = who(request);
      if (!me) return fail("sign in first", 401);

      if (path === "/register" && method === "POST") return register(request, me);
      if (path === "/presence" && (method === "POST" || method === "DELETE")) return presence(method, me);

      if (path.startsWith("/stream/twitch")) {
        if (!twitchClientId) return json({ error: "Twitch is not set up on the Space Client server yet" });
        if (path === "/stream/twitch/start") return twitchStart(me);
        if (path === "/stream/twitch/poll") return twitchPoll(me);
        if (path === "/stream/twitch/unlink") {
          db.prepare("DELETE FROM twitch WHERE uuid = ?").run(me.uuid);
          return json({ ok: true });
        }
        if (path === "/stream/twitch" && method === "GET") return twitchStatus(me);
      }
      return fail("Not found", 404);
    },
  };
}

function dashed(id) {
  if (id.includes("-")) return id;
  return [id.slice(0, 8), id.slice(8, 12), id.slice(12, 16), id.slice(16, 20), id.slice(20)].join("-");
}

function json(body, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function fail(error, status = 400) {
  return json({ ok: false, error }, status);
}
