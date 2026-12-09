import net from "node:net";
import { randomBytes } from "node:crypto";

/**
 * Hosting a singleplayer world without touching the router.
 *
 * The host's game cannot be reached from outside, but it can reach out. So it
 * keeps one connection open to this server (the control line), and every
 * player who connects to <code>.<host>:<port> is handed through:
 *
 *   player --TCP--> here :25565 --"open <id>"--> host's control line
 *   host   --opens /tunnel/stream/<id>--> here, bytes are piped both ways
 *   host side pipes that to its own world on 127.0.0.1
 *
 * Which world a player wants is in the very first packet every Minecraft
 * client sends, the handshake: it carries the address the player typed. With
 * sslip.io, any name under 92-5-178-223.sslip.io points at this machine, so
 * the first label is the world's code. Players need nothing but Minecraft.
 *
 * Encryption and the Mojang login stay between the player and the host's
 * game; this only moves bytes.
 *
 * The host's two kinds of connection come in as HTTP upgrades on the HTTPS
 * port, so they ride the same certificate and the same firewall rule.
 */

const HANDSHAKE_TIMEOUT_MS = 5_000;
const OPEN_TIMEOUT_MS = 10_000;
const PING_MS = 20_000;
const CONTROL_IDLE_MS = 70_000;
const MAX_STREAMS = 40;
const MAX_PENDING_PER_IP = 8;

export function tunnels({ identify, codeFor, publicHost, publicPort }) {
  /** code -> { socket, uuid, name, streams } */
  const controls = new Map();
  /** stream id -> { player, buffered, code, timer } */
  const pending = new Map();
  const pendingPerIp = new Map();

  const address = (code) => `${code}.${publicHost}` + (publicPort === 25565 ? "" : `:${publicPort}`);

  // ------------------------------------------------------------ host side

  function upgrade(request, socket, head) {
    const url = new URL(request.url, "http://local");
    if ((request.headers.upgrade || "").toLowerCase() !== "spaceclient-tunnel") return refuse(socket, 400);

    if (url.pathname === "/tunnel/control") {
      const header = request.headers.authorization || "";
      const me = identify(header.startsWith("Bearer ") ? header.slice(7) : "");
      if (!me) return refuse(socket, 401);
      accepted(socket);
      control(socket, me);
      return;
    }

    const match = url.pathname.match(/^\/tunnel\/stream\/([a-f0-9]{32})$/);
    if (match) {
      const waiting = pending.get(match[1]);
      if (!waiting) return refuse(socket, 404);
      pending.delete(match[1]);
      clearTimeout(waiting.timer);
      release(waiting.ip);
      accepted(socket);
      join(socket, waiting, head);
      return;
    }
    refuse(socket, 404);
  }

  function control(socket, me) {
    const code = codeFor(me.uuid);
    const before = controls.get(code);
    if (before) before.socket.destroy(); // the same player again: the new line wins

    const entry = { socket, uuid: me.uuid, name: me.name, streams: new Set() };
    controls.set(code, entry);
    socket.setNoDelay(true);
    line(socket, { ok: true, code, address: address(code), port: publicPort });
    console.log(`tunnel: ${me.name} hosts as ${code}`);

    let lastHeard = Date.now();
    socket.on("data", () => { lastHeard = Date.now(); });
    const pinger = setInterval(() => {
      if (Date.now() - lastHeard > CONTROL_IDLE_MS) return socket.destroy();
      line(socket, { ping: Date.now() });
    }, PING_MS);

    const gone = () => {
      clearInterval(pinger);
      if (controls.get(code) === entry) controls.delete(code);
      for (const stream of entry.streams) stream.destroy();
    };
    socket.on("close", gone);
    // Node's HTTP server keeps upgraded sockets half open: an "end" from the
    // host would otherwise leave the world listed as online
    socket.on("end", () => socket.destroy());
    socket.on("error", () => socket.destroy());
  }

  function join(hostSide, waiting, head) {
    const { player, buffered } = waiting;
    const owner = controls.get(waiting.code);
    if (owner) {
      owner.streams.add(hostSide);
      hostSide.on("close", () => owner.streams.delete(hostSide));
    }
    hostSide.setNoDelay(true);
    if (head && head.length) player.write(head);
    hostSide.write(buffered);
    player.pipe(hostSide);
    hostSide.pipe(player);
    const end = () => { player.destroy(); hostSide.destroy(); };
    player.on("close", end); hostSide.on("close", end);
    hostSide.on("end", end);
    player.on("error", end); hostSide.on("error", end);
    player.resume();
  }

  // ------------------------------------------------------------ player side

  const players = net.createServer((player) => {
    const ip = player.remoteAddress || "";
    let buffered = Buffer.alloc(0);
    player.setNoDelay(true);
    player.setTimeout(HANDSHAKE_TIMEOUT_MS, () => player.destroy());
    player.on("error", () => player.destroy());

    const onData = (chunk) => {
      buffered = Buffer.concat([buffered, chunk]);
      if (buffered.length > 4096 || buffered[0] === 0xfe) return player.destroy(); // too long, or a pre-1.7 ping
      let hello;
      try { hello = readHandshake(buffered); } catch { return player.destroy(); }
      if (!hello) return; // not all of it yet
      player.off("data", onData);
      player.pause();
      player.setTimeout(0);
      route(player, ip, buffered, hello);
    };
    player.on("data", onData);
  });

  function route(player, ip, buffered, hello) {
    const host = hello.address.split("\0")[0].replace(/\.$/, "").toLowerCase();
    const code = host.endsWith("." + publicHost) ? host.slice(0, -(publicHost.length + 1)).split(".").pop() : "";
    const owner = controls.get(code);

    if (!owner) return offline(player, buffered.subarray(hello.length), hello, code);
    if (owner.streams.size >= MAX_STREAMS) return player.destroy();
    if ((pendingPerIp.get(ip) || 0) >= MAX_PENDING_PER_IP) return player.destroy();

    const id = randomBytes(16).toString("hex");
    pendingPerIp.set(ip, (pendingPerIp.get(ip) || 0) + 1);
    const timer = setTimeout(() => {
      if (pending.delete(id)) { release(ip); player.destroy(); }
    }, OPEN_TIMEOUT_MS);
    pending.set(id, { player, buffered, code, timer, ip });
    player.on("close", () => {
      if (pending.delete(id)) { clearTimeout(timer); release(ip); }
    });
    line(owner.socket, { open: id });
  }

  /** Nobody hosts under that name: say so in the server list and on joining. */
  function offline(player, rest, hello, code) {
    const text = code ? "Diese Welt ist gerade nicht online" : "Space Client: Welt-Adresse fehlt";
    if (hello.next === 2) {
      // Login: the disconnect packet, then close
      player.end(packet(0x00, mcString(JSON.stringify({ text }))));
      return;
    }
    if (hello.next !== 1) return player.destroy();

    const status = JSON.stringify({
      version: { name: "Space Client", protocol: hello.protocol },
      players: { max: 0, online: 0 },
      description: { text: "§7" + text },
    });
    let input = rest;
    let answered = false;
    const handle = () => {
      for (;;) {
        const frame = readFrame(input);
        if (!frame) return;
        input = input.subarray(frame.length);
        if (frame.id === 0x00 && !answered) {
          answered = true;
          player.write(packet(0x00, mcString(status)));
        } else if (frame.id === 0x01) {
          player.end(packet(0x01, frame.body));
          return;
        }
      }
    };
    player.setTimeout(HANDSHAKE_TIMEOUT_MS, () => player.destroy());
    player.on("data", (chunk) => { input = Buffer.concat([input, chunk]); if (input.length > 4096) player.destroy(); else handle(); });
    player.resume();
    handle();
  }

  function release(ip) {
    const n = (pendingPerIp.get(ip) || 1) - 1;
    if (n <= 0) pendingPerIp.delete(ip); else pendingPerIp.set(ip, n);
  }

  return {
    upgrade,
    players,
    listen(port = publicPort, done) { players.listen(port, done); return players; },
    stats: () => ({ worlds: controls.size, waiting: pending.size }),
  };
}

// ------------------------------------------------------------ the protocol bits

function accepted(socket) {
  socket.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: spaceclient-tunnel\r\nConnection: Upgrade\r\n\r\n");
}

function refuse(socket, status) {
  socket.end(`HTTP/1.1 ${status} No\r\nConnection: close\r\nContent-Length: 0\r\n\r\n`);
}

function line(socket, object) {
  if (!socket.destroyed) socket.write(JSON.stringify(object) + "\n");
}

function readVarInt(buffer, offset) {
  let value = 0;
  for (let i = 0; i < 5; i++) {
    if (offset + i >= buffer.length) return null;
    const byte = buffer[offset + i];
    value |= (byte & 0x7f) << (7 * i);
    if (!(byte & 0x80)) return { value, size: i + 1 };
  }
  throw new Error("varint too long");
}

function varInt(value) {
  const out = [];
  let v = value >>> 0;
  do {
    let byte = v & 0x7f;
    v >>>= 7;
    if (v) byte |= 0x80;
    out.push(byte);
  } while (v);
  return Buffer.from(out);
}

function mcString(text) {
  const bytes = Buffer.from(text, "utf8");
  return Buffer.concat([varInt(bytes.length), bytes]);
}

function packet(id, body) {
  const inner = Buffer.concat([varInt(id), body]);
  return Buffer.concat([varInt(inner.length), inner]);
}

/** One length-prefixed packet: { id, body, length } or null if incomplete. */
function readFrame(buffer) {
  try {
    const size = readVarInt(buffer, 0);
    if (!size || buffer.length < size.size + size.value) return null;
    const start = size.size;
    const id = readVarInt(buffer, start);
    if (!id) return null;
    return { id: id.value, body: buffer.subarray(start + id.size, start + size.value), length: start + size.value };
  } catch { return null; }
}

/** The handshake: protocol, address typed, port, next state - or null while incomplete. */
export function readHandshake(buffer) {
  const frame = readFrame(buffer);
  if (!frame) return null;
  if (frame.id !== 0x00) throw new Error("not a handshake");
  let at = 0;
  const protocol = readVarInt(frame.body, at); at += protocol.size;
  const length = readVarInt(frame.body, at); at += length.size;
  const address = frame.body.subarray(at, at + length.value).toString("utf8"); at += length.value;
  at += 2; // port
  const next = readVarInt(frame.body, at);
  return { protocol: protocol.value, address, next: next ? next.value : 0, length: frame.length };
}

export const _test = { varInt, mcString, packet };
