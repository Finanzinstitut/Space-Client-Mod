import { test } from "node:test";
import assert from "node:assert/strict";
import net from "node:net";
import { createServer } from "node:http";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { createApp, nodeHandler, upgradeHandler } from "../src/main.mjs";
import { _test } from "../src/tunnel.mjs";

const { varInt, mcString, packet } = _test;
const realFetch = globalThis.fetch;

function handshake(address, next) {
  const port = Buffer.alloc(2); port.writeUInt16BE(25565);
  return packet(0x00, Buffer.concat([varInt(775), mcString(address), port, varInt(next)]));
}

/** Opens one of the host's upgrade connections, the way the mod does. */
function upgradeTo(port, path, token) {
  return new Promise((resolve, reject) => {
    const socket = net.connect(port, "127.0.0.1", () => {
      socket.write(`GET ${path} HTTP/1.1\r\nHost: x\r\nUpgrade: spaceclient-tunnel\r\nConnection: Upgrade\r\n`
        + (token ? `Authorization: Bearer ${token}\r\n` : "") + "\r\n");
    });
    let data = Buffer.alloc(0);
    const onData = (chunk) => {
      data = Buffer.concat([data, chunk]);
      const end = data.indexOf("\r\n\r\n");
      if (end < 0) return;
      socket.off("data", onData);
      const status = Number(data.toString("latin1").split(" ")[1]);
      resolve({ socket, status, rest: data.subarray(end + 4) });
    };
    socket.on("data", onData);
    socket.on("error", reject);
  });
}

function lines(socket, first) {
  const queue = []; const waiters = []; let buffer = first.toString();
  const push = () => {
    let i;
    while ((i = buffer.indexOf("\n")) >= 0) {
      const obj = JSON.parse(buffer.slice(0, i)); buffer = buffer.slice(i + 1);
      if (waiters.length) waiters.shift()(obj); else queue.push(obj);
    }
  };
  socket.on("data", (c) => { buffer += c.toString(); push(); });
  push();
  return () => queue.length ? Promise.resolve(queue.shift()) : new Promise((r) => waiters.push(r));
}

test("a player reaches a hosted world through the tunnel, and an offline one says so", async () => {
  const dir = mkdtempSync(join(tmpdir(), "tun-"));
  globalThis.fetch = async (url) => String(url).includes("hasJoined")
    ? Response.json({ id: "11111111111111111111111111111111", name: "Alice_MC" })
    : new Response(null, { status: 404 });
  const app = createApp({ dataDir: dir, fetchImpl: globalThis.fetch, waits: [], tunnelPort: 0, publicHost: "1-2-3-4.sslip.io" });
  const handler = nodeHandler(app);
  const web = createServer(handler);
  web.on("upgrade", upgradeHandler(app, handler));
  await new Promise((d) => web.listen(0, d));
  const players = app.tunnel.listen(0);
  await new Promise((d) => players.once("listening", d));
  const webPort = web.address().port, playerPort = players.address().port;

  // The host's own "world": answers every byte with the same byte, upper-cased
  const open = new Set();
  const world = net.createServer((s) => { open.add(s); s.on("data", (c) => s.write(Buffer.from(c.toString().toUpperCase()))); });
  await new Promise((d) => world.listen(0, d));

  try {
    const session = await (await realFetch(`http://127.0.0.1:${webPort}/badges/np/session`, { method: "POST",
      headers: { "X-Space-Name": "Alice_MC", "X-Space-Server": "ab12" } })).json();

    const refused = await upgradeTo(webPort, "/tunnel/control", "wrong");
    assert.equal(refused.status, 401);

    const control = await upgradeTo(webPort, "/tunnel/control", session.token);
    assert.equal(control.status, 101);
    const next = lines(control.socket, control.rest);
    const hello = await next();
    assert.equal(hello.ok, true);
    assert.match(hello.address, /^[a-z2-9]{6}\.1-2-3-4\.sslip\.io(:\d+)?$/);

    // The host answers "open" the way the mod does: a stream, piped to its world
    (async () => {
      for (;;) {
        const msg = await next();
        if (!msg.open) continue;
        const stream = await upgradeTo(webPort, `/tunnel/stream/${msg.open}`);
        const local = net.connect(world.address().port, "127.0.0.1");
        open.add(local); open.add(stream.socket);
        if (stream.rest.length) local.write(stream.rest);
        stream.socket.pipe(local); local.pipe(stream.socket);
      }
    })();

    // A player types <code>.1-2-3-4.sslip.io
    const player = net.connect(playerPort, "127.0.0.1");
    await new Promise((d) => player.once("connect", d));
    const shake = handshake(`${hello.code}.1-2-3-4.sslip.io`, 2);
    player.write(Buffer.concat([shake, Buffer.from("hello world")]));
    const expected = Buffer.from(Buffer.concat([shake, Buffer.from("hello world")]).toString().toUpperCase());
    let got = Buffer.alloc(0);
    await new Promise((d) => player.on("data", (c) => { got = Buffer.concat([got, c]); if (got.length >= expected.length) d(); }));
    assert.deepEqual(got, expected);
    player.destroy();

    // An unknown world: the server list shows it as offline
    const pinger = net.connect(playerPort, "127.0.0.1");
    await new Promise((d) => pinger.once("connect", d));
    pinger.write(Buffer.concat([handshake("zzzzzz.1-2-3-4.sslip.io", 1), packet(0x00, Buffer.alloc(0))]));
    let answer = Buffer.alloc(0);
    await new Promise((d) => pinger.on("data", (c) => { answer = Buffer.concat([answer, c]); if (answer.toString().includes("}")) d(); }));
    assert.match(answer.toString(), /nicht online/);
    pinger.destroy();

    // Java asks for h2c on plain HTTP; that must still be answered normally
    const h2c = await new Promise((done) => {
      const s = net.connect(webPort, "127.0.0.1", () => s.write("GET /health HTTP/1.1\r\nHost: x\r\nConnection: Upgrade, HTTP2-Settings\r\nUpgrade: h2c\r\nHTTP2-Settings: AAEAAEAAAAIAAAAA\r\n\r\n"));
      let text = ""; s.on("data", (c) => { text += c; }); s.on("end", () => done(text)); s.on("close", () => done(text));
    });
    assert.match(h2c, /^HTTP\/1\.1 200/);
    assert.match(h2c, /spaceclient-server/);

    const health = await (await realFetch(`http://127.0.0.1:${webPort}/health`)).json();
    assert.equal(health.worlds.worlds, 1);

    // The host hangs up the way Java does (a FIN): the world is gone at once
    control.socket.end();
    await new Promise((d) => setTimeout(d, 200));
    const after = await (await realFetch(`http://127.0.0.1:${webPort}/health`)).json();
    assert.equal(after.worlds.worlds, 0);
  } finally {
    globalThis.fetch = realFetch;
    for (const s of open) s.destroy();
    world.close(); players.close(); web.close();
    rmSync(dir, { recursive: true, force: true });
  }
});
