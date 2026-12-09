# Space Client Server

Alles Web-Zeug von Space Client auf einem eigenen Server (Oracle, 92.5.178.223):

| Pfad | Was | Vorher |
|---|---|---|
| `/friends/...` | Freunde, Anfragen, Nachrichten, Gruppen, Songs der Freunde | Cloudflare-Worker `spaceclient-friends` (Code unverändert übernommen) |
| `/badges/...` | Badge über dem Namen, „spielt gerade“, Twitch-Follower | Cloudflare-Worker `spaceclient-badges` |
| `/tunnel/...` + Port 25565 | **Welt hosten ohne Router**: das Spiel verbindet sich nach draußen hierher, Freunde joinen über `<code>.92-5-178-223.sslip.io` | UPnP / Portfreigabe im Router |
| `/proxy/...` | Lyrics (LRCLIB, NetEase) und Cover (Deezer, iTunes), **zwischengespeichert** | direkt bei den Seiten |

Ein Song, den irgendwer schon einmal gehört hat, kommt danach in Millisekunden
statt in einer halben Sekunde, und Ausfälle oder Limits von LRCLIB treffen die
Spieler kaum noch.

Die Mod (ab 1.69.1) nutzt `https://92-5-178-223.sslip.io:9443` und nimmt
automatisch die alten Adressen, solange der Server nicht erreichbar ist.
MineOS läuft schon auf dem Server und wird hiervon nicht angefasst.

## Installieren / aktualisieren

Auf dem Server (per SSH):

```bash
curl -fsSL https://raw.githubusercontent.com/Finanzinstitut/Space-Client-Mod/main/server/install.sh | sudo bash
```

Das Skript installiert Node.js, legt den Dienst `spaceclient-server` an,
übernimmt das Zertifikat, das für `92-5-178-223.sslip.io` schon auf dem Server
liegt (das Panel dort hat es schon; Port 8443 gehört ihm, deshalb 9443), öffnet Port 9443 in der
Server-Firewall und zeigt am Ende zwei Dinge, die nur du machen kannst:

1. **Oracle-Konsole:** Port 9443 (TCP) in der Security List freigeben.
2. **Freunde-Daten umziehen:** den angezeigten Schlüssel als GitHub-Secret
   `SPACE_SERVER_IMPORT_KEY` anlegen, dann *Actions → Move friends to own
   server → Run workflow*.

Nochmal ausführen = Update, die Daten bleiben.

**Welt hosten:** Pausemenü → Host World. Die Mod öffnet die Welt und meldet sie
beim Server an; die Adresse (immer dieselbe pro Account) steht im Chat und lässt
sich im Host-Menü kopieren. Freunde: Multiplayer → Direkt verbinden → Adresse,
mit ganz normalem Minecraft. Die Mojang-Anmeldung und Verschlüsselung laufen
zwischen Freund und deiner Welt; der Server reicht nur Bytes durch. Ist der
Server nicht erreichbar, versucht die Mod wie früher UPnP.

Twitch braucht eine eigene Twitch-App (dev.twitch.tv → Console → Register
Application, Kategorie „Game Integration“, Client-Typ „Public“). Dann:

```bash
curl -fsSL https://raw.githubusercontent.com/Finanzinstitut/Space-Client-Mod/main/server/install.sh | sudo TWITCH_CLIENT_ID=deine-client-id bash
```

## Nachsehen

```bash
curl -s https://92-5-178-223.sslip.io:9443/health      # läuft er?
sudo journalctl -u spaceclient-server -n 50            # Log
sudo systemctl restart spaceclient-server              # neu starten
```

Daten: `/var/lib/spaceclient-server` (SQLite). Einstellungen:
`/etc/spaceclient-server/server.env`.

## Entwickeln

```bash
cd server && npm test        # Tests mit falschem Mojang/LRCLIB
PORT=18443 DATA_DIR=/tmp/scs node src/main.mjs   # ohne TLS_* läuft er per HTTP
```

In der Mod: `-Dspaceclient.server=http://127.0.0.1:18443` zeigt auf einen
lokalen Server, `-Dspaceclient.server=` schaltet ihn ab.
