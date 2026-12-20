# Eigene Emotes

Ein Emote ist eine kleine JSON-Datei: ein paar Zeitpunkte, an denen Kopf,
Körper, Arme und Beine bestimmte Winkel haben. Dazwischen wird weich
übergeblendet.

```json
{
  "id": "heart",
  "name": "Heart",
  "duration": 2.4,
  "loop": false,
  "frames": [
    { "t": 0.0,  "rightArm": [0, 0, 0],        "leftArm": [0, 0, 0] },
    { "t": 0.35, "rightArm": [-150, -20, -35], "leftArm": [-150, 20, 35], "head": [-10, 0, 0] },
    { "t": 1.9,  "rightArm": [-150, -20, -35], "leftArm": [-150, 20, 35], "head": [-10, 0, 0] },
    { "t": 2.4,  "rightArm": [0, 0, 0],        "leftArm": [0, 0, 0],      "head": [0, 0, 0] }
  ]
}
```

| Feld | Bedeutung |
|---|---|
| `id` | kleingeschrieben, nur `a-z 0-9 _ -`, höchstens 32 Zeichen, eindeutig |
| `name` | was im Emote-Rad steht (höchstens 24 Zeichen) |
| `duration` | Länge in Sekunden (bis 30) |
| `loop` | `true` = läuft, bis man sich bewegt |
| `frames` | Zeitpunkte `t` (Sekunden) mit Winkeln in Grad `[x, y, z]` |

Körperteile: `head`, `body`, `rightArm`, `leftArm`, `rightLeg`, `leftLeg`.
Ein Teil, das in keinem Frame vorkommt, macht seine normale Bewegung weiter.

Winkel (wie im Spielmodell):

- **Arm/Bein x:** negativ = nach vorne/oben (−90 = waagerecht nach vorne, −180 = senkrecht nach oben), positiv = nach hinten
- **Arm z:** rechter Arm positiv = zur Seite nach außen, linker Arm negativ = nach außen
- **Arm y:** dreht den Arm nach innen/außen (rechter Arm negativ = Hand zur Körpermitte)
- **Kopf x:** positiv = nach unten schauen, negativ = nach oben; **Kopf y** = links/rechts drehen; **Kopf z** = neigen

Die eingebauten Emotes liegen in
`src/main/resources/assets/spaceclient/emotes/` und sind gute Vorlagen.

## Wo die Datei hin muss

**Nur zum Ausprobieren (nur du siehst es):** in den Ordner
`config/spaceclient/emotes/` der Instanz legen (im Launcher: Instanz →
Ordner öffnen). Das Emote-Rad liest den Ordner beim Start.

**Für alle Space-Client-Spieler:** in `server/emotes/` in diesem Repository
legen (oder auf dem Server direkt nach `/var/lib/spaceclient-server/emotes/`)
und den Server aktualisieren:

```bash
curl -fsSL https://raw.githubusercontent.com/Finanzinstitut/Space-Client-Mod/main/server/install.sh | sudo bash
```

Die Clients holen die Liste beim Start und alle zehn Minuten; ein Emote, das
jemand abspielt und das ein Client noch nicht kennt, holt er sofort nach.
Dateien, die keine gültigen Emotes sind, werden übersprungen.
