import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { createServer } from "node:http";
import { DatabaseSync } from "node:sqlite";
import { readFileSync } from "node:fs";
import { createApp, nodeHandler } from "../src/main.mjs";

const PLAYERS = { Alice_MC: "11111111111111111111111111111111", Bob_MC: "22222222222222222222222222222222" };

function fakeInternet() {
  const calls = [];
  const impl = async (url) => {
    const text = String(url);
    calls.push(text);
    if (text.includes("hasJoined")) {
      const name = new URL(text).searchParams.get("username");
      return PLAYERS[name]
        ? Response.json({ id: PLAYERS[name], name })
        : new Response(null, { status: 204 });
    }
    if (text.includes("users/profiles/minecraft/") || text.includes("profile/lookup/name/")) {
      const name = decodeURIComponent(text.split("/").pop());
      const id = Object.entries(PLAYERS).find(([n]) => n.toLowerCase() === name.toLowerCase());
      return id ? Response.json({ id: id[1], name: id[0] }) : new Response(null, { status: 404 });
    }
    if (text.startsWith("https://lrclib.net/api/get")) {
      return text.includes("Unknown")
        ? new Response('{"code":404}', { status: 404, headers: { "content-type": "application/json" } })
        : Response.json({ syncedLyrics: "[00:01.00] hello" });
    }
    return new Response("nope", { status: 404 });
  };
  return { impl, calls };
}

async function start(options = {}) {
  const dir = mkdtempSync(join(tmpdir(), "scs-"));
  const net = fakeInternet();
  const app = createApp({ dataDir: dir, fetchImpl: net.impl, waits: [], importKey: "k".repeat(40),
                          friendsEnv: { HANDSHAKE_RETRY_MS: "0" }, ...options });
  globalThis.fetch = net.impl; // the friends worker uses the global fetch
  const server = createServer(nodeHandler(app));
  await new Promise((done) => server.listen(0, done));
  const base = `http://127.0.0.1:${server.address().port}`;
  return { base, net, app, close: () => { server.close(); rmSync(dir, { recursive: true, force: true }); } };
}

const realFetch = globalThis.fetch;
const call = (url, init) => realFetch(url, init);

test("health answers", async () => {
  const s = await start();
  try {
    const body = await (await call(s.base + "/health")).json();
    assert.equal(body.ok, true);
    assert.equal(body.twitch, false);
  } finally { s.close(); }
});

test("badges: session, register, presence, roster, leave", async () => {
  const s = await start();
  try {
    const refused = await call(s.base + "/badges/np/session", { method: "POST",
      headers: { "X-Space-Name": "Mallory", "X-Space-Server": "abc" } });
    assert.equal(refused.status, 403);

    const session = await (await call(s.base + "/badges/np/session", { method: "POST",
      headers: { "X-Space-Name": "Alice_MC", "X-Space-Server": "abc123" } })).json();
    assert.ok(session.token.length >= 32);
    assert.equal(session.expiresIn, 3600);
    const auth = { Authorization: "Bearer " + session.token };

    assert.equal((await call(s.base + "/badges/register", { method: "POST", headers: auth, body: '{"version":"1.69.0"}' })).status, 200);
    assert.equal((await call(s.base + "/badges/presence", { method: "POST", headers: auth })).status, 200);
    let roster = await (await call(s.base + "/badges/users")).json();
    assert.deepEqual(roster.users, ["11111111-1111-1111-1111-111111111111"]);

    await call(s.base + "/badges/presence", { method: "DELETE", headers: auth });
    roster = await (await call(s.base + "/badges/users")).json();
    assert.equal(roster.count, 0);

    assert.equal((await call(s.base + "/badges/presence", { method: "POST", headers: { Authorization: "Bearer nope" } })).status, 401);
    const twitch = await (await call(s.base + "/badges/stream/twitch", { headers: auth })).json();
    assert.match(twitch.error, /not set up/);
  } finally { s.close(); }
});

test("friends worker runs under /friends", async () => {
  const s = await start();
  try {
    const login = async (name) => (await (await call(s.base + "/friends/session", { method: "POST",
      headers: { "X-Space-Name": name, "X-Space-Server": "beef" } })).json()).token;
    const alice = await login("Alice_MC");
    const bob = await login("Bob_MC");
    assert.ok(alice && bob);

    const asked = await call(s.base + "/friends/friends/request", { method: "POST",
      headers: { Authorization: "Bearer " + alice, "Content-Type": "application/json" }, body: '{"name":"Bob_MC"}' });
    assert.equal(asked.status, 200, await asked.clone().text());

    const list = await (await call(s.base + "/friends/friends", { headers: { Authorization: "Bearer " + bob } })).json();
    assert.equal(JSON.stringify(list).includes("Alice_MC"), true, JSON.stringify(list));
  } finally { s.close(); }
});

test("lyrics are fetched once and then served from the cache", async () => {
  const s = await start();
  try {
    const url = s.base + "/proxy/lrclib.net/api/get?artist_name=A&track_name=B";
    const first = await call(url);
    assert.equal(first.status, 200);
    assert.equal((await first.json()).syncedLyrics, "[00:01.00] hello");
    await call(url);
    await call(url);
    assert.equal(s.net.calls.filter((c) => c.includes("lrclib")).length, 1);

    const miss = s.base + "/proxy/lrclib.net/api/get?artist_name=Unknown&track_name=B";
    assert.equal((await call(miss)).status, 404);
    assert.equal((await call(miss)).status, 404);
    assert.equal(s.net.calls.filter((c) => c.includes("Unknown")).length, 1);

    assert.equal((await call(s.base + "/proxy/example.com/x")).status, 403);
    assert.equal((await call(s.base + "/proxy/lrclib.net/api/get", { method: "POST", body: "x" })).status, 405);
  } finally { s.close(); }
});

test("a D1 export moves in, and a wrong key is turned away", async () => {
  const s = await start();
  try {
    // An export the way wrangler writes it
    const source = new DatabaseSync(":memory:");
    source.exec(readFileSync(new URL("../../worker/friends/schema.sql", import.meta.url), "utf8"));
    source.exec("CREATE TABLE _cf_KV (key TEXT PRIMARY KEY, value BLOB)");
    source.exec("INSERT INTO players (uuid, name, seen) VALUES ('11111111-1111-1111-1111-111111111111', 'Alice_MC', 1)");
    const dump = "PRAGMA defer_foreign_keys=TRUE;\n" +
      source.prepare("SELECT sql FROM sqlite_master WHERE type='table' AND sql IS NOT NULL").all().map((r) => r.sql + ";").join("\n") +
      "\nINSERT INTO \"players\" (\"uuid\",\"name\",\"seen\") VALUES('11111111-1111-1111-1111-111111111111','Alice_MC',1);\n" +
      "INSERT INTO \"_cf_KV\" VALUES('a','b');\n";

    const wrong = await call(s.base + "/admin/import-friends", { method: "POST", headers: { Authorization: "Bearer x" }, body: dump });
    assert.equal(wrong.status, 401);

    const ok = await (await call(s.base + "/admin/import-friends", { method: "POST",
      headers: { Authorization: "Bearer " + "k".repeat(40) }, body: dump })).json();
    assert.equal(ok.ok, true, JSON.stringify(ok));
    assert.equal(ok.imported.players, 1);
    assert.equal(ok.imported._cf_KV, undefined);
    const row = await s.app.friendsDb.prepare("SELECT name FROM players WHERE uuid = ?").bind("11111111-1111-1111-1111-111111111111").first();
    assert.equal(row.name, "Alice_MC");
  } finally { s.close(); }
});

test("emotes: play, see, stop, custom list", async () => {
  const s = await start();
  try {
    const session = await (await call(s.base + "/badges/np/session", { method: "POST",
      headers: { "X-Space-Name": "Alice_MC", "X-Space-Server": "abc123" } })).json();
    const auth = { Authorization: "Bearer " + session.token, "content-type": "application/json" };

    const list = await (await call(s.base + "/emotes/list")).json();
    assert.ok(list.emotes.some((e) => e.id === "heart"), "the repository's custom emote is listed");

    assert.equal((await call(s.base + "/emotes/play", { method: "POST", body: '{"emote":"wave"}' })).status, 401);
    assert.equal((await call(s.base + "/emotes/play", { method: "POST", headers: auth, body: '{"emote":"../x"}' })).status, 400);
    const played = await (await call(s.base + "/emotes/play", { method: "POST", headers: auth, body: '{"emote":"wave"}' })).json();
    assert.equal(played.ok, true);

    const seen = await (await call(s.base + "/emotes/active?uuids=11111111-1111-1111-1111-111111111111,2222")).json();
    assert.equal(seen.plays.length, 1);
    assert.equal(seen.plays[0].emote, "wave");
    assert.ok(seen.now >= seen.plays[0].at);

    assert.equal((await call(s.base + "/emotes/play", { method: "POST", headers: auth, body: '{"emote":"clap"}' })).status, 429);

    await call(s.base + "/emotes/play", { method: "DELETE", headers: auth });
    const after = await (await call(s.base + "/emotes/active?uuids=11111111111111111111111111111111")).json();
    assert.equal(after.plays.length, 0);
  } finally { s.close(); }
});
