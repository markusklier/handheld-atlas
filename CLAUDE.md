# Handheld Atlas – Pflegeanleitung für den KI-Agenten

Handheld Atlas ist ein spielzentrierter Discovery-Browser für Android-Handhelds (Referenzgerät: **AYN Thor**, zwei Displays).
Man startet beim **Spiel** und sieht alle Wege, es zu spielen: Emulation, native Ports/Decomps/Recomps, Source-Ports,
PC-Laufzeiten, Dual-Screen-Mods, Companions, Mods. Die Datenbank pflegt sich selbst: ein täglicher Watcher (ohne KI)
und du, der Pflege-Agent. **Es gibt keine Freigabe durch einen Menschen** – was du committest, ist sofort in der App.
Deshalb: nur Belegtes eintragen, KI-Funde immer als `ai-unverified` markieren, und `validate` muss grün sein.

Alle Texte, die in der App erscheinen, sind **Deutsch mit echten Umlauten** (ä ö ü ß, nicht ae/oe/ue).

**Neu in einer Session?** Zuerst `docs/KONTEXT.md` lesen: Entscheidungen von Markus (privat, Budget, was verworfen
wurde). Für die Atlas-App und den Setup-Assistenten: `docs/SETUP.md`.

## Aufbau

```
data/games/<id>.json   ein Spiel pro Datei (701+). Spiele ohne "routes" sind reine Index-Einträge.
data/projects.json     Emulatoren, Ports, Launcher, Mods, Companions, Verzeichnisse (mit GitHub-Repo → Watcher verfolgt Releases)
data/platforms.json    allgemeine Wege je Originalplattform (z. B. SNES → RetroArch/Snes9x)
data/inbox.json        Rohfunde des Watchers ("leads"), "rejected" (verworfene URLs), "agent" (dein Laufbericht)
data/changelog.json    Einträge für den Reiter „Neu“ (neueste zuerst)
data/meta.json         erlaubte Werte: kinds, features, verification, effort, targets, devices
data/watch.json        Suchanfragen/Feeds des Watchers – darfst du erweitern
app/                   die Web-App (lädt dist/data.json)
app/setup.js           Setup-Assistent in der Oberfläche (Einrichten, Messfahrt, Feintuning, zwei Bildschirme) – docs/SETUP.md
android/               Atlas-App (Kotlin, WebView + native Brücke); die Action „Android-App“ baut und veröffentlicht die APK
data/setup/            Setup-Daten: devices, apps (handverlesen!), policy, runs/<spiel>.json (Messfahrten), selftest, learned, recipes/<spiel>.json (Profile aus der Werkstatt)
scripts/atlas.py       validate | build | stats | format | repair | check | merge | split
scripts/watch.py       Watcher (läuft täglich als GitHub Action)
scripts/covers.py      Cover + Originalscreenshots aus libretro-thumbnails
scripts/media.py       Spielweg-Screenshots aus Projekt-READMEs, Steam- und Wikipedia-Cover
scripts/images.py      Bilder aus Seiten holen (YouTube-Vorschaubild, GitHub, Steam, Google Play, Wikipedia, Artikel)
scripts/reddit.py      Reddit-Quelle: Abholliste für den Handheld + Rückmeldung übernehmen (`reddit-images:`), siehe docs/REDDIT.md
scripts/setup.py       Setup-Daten prüfen/bündeln, Rückmeldungen vom Gerät übernehmen (`setup-report:`), siehe docs/SETUP.md
scripts/push.sh        Commit + Push der Workflows; gitsync.py führt JSON-Konflikte paralleler Läufe zusammen
scripts/wikidata.py    Stufe 0/1 (kostenlos): Jahre, Plattformen, Fassungen, Genre, offizielle Android-Fassung, ganze Reihen
scripts/ai_research.py KI-Recherche über die OpenAI-API (GitHub Action „KI-Recherche“), schreibt "by": "ai-research"
scripts/ai_vision.py   KI-Bildprüfung neuer Screenshots (readme/ai/reddit → ai-verified, ai-unclear oder entfernt)
scripts/emuready.py    Community-Berichte von EmuReady (Geräte mit dem Chip des Thor) → versions[].reports
scripts/franchises.py  Reihen-Prüfung; `--fix` korrigiert (läuft täglich im Watcher)
scripts/quality.py     Datenregeln (in repair): eine Fassung je Plattform, Remake-Neuauflagen zum Remake; `atlas.py check`
scripts/series.py      Reihe in einem Zug: vervollständigen + Basisprofil, Fassungen, Cover, Bilder für jedes Spiel (kostenlos)
scripts/dualsim.mjs    Zwei-Bildschirm-Simulator für app/dual.js (Bilder + Stresstest, ohne Gerät) – docs/SETUP.md
```

### Grundidee: Spiel → Fassungen → Spielwege
- **Fassung** (`versions[]`) = welche Version des Spiels: Original, Portierung, offizielle Android-Fassung, Remaster,
  Remake, Neuauflage, Sammlung – jeweils mit Plattformen, Jahr und Eigenschaften (`traits`, z. B. Crossplay, Mods).
- **Spielweg** (`routes[]`) = womit man **eine** Fassung auf dem Gerät spielt; `release` verweist auf die Fassung.
  Ein Decomp/Recomp/Source-Port gehört zu der Fassung, deren Spieldaten er braucht (Zelda64Recomp → N64-Fassung).
- Allgemeine Emulatoren je Plattform (`platforms.json`) zeigt die App automatisch unter jeder Fassung an – nicht
  als Spielweg eintragen, außer es gibt spielspezifische Belege (Patches, Einstellungen, Kompatibilitätsberichte).
- Ist eine Fassung offiziell für Android erschienen, steht `"Android"` in ihren `platforms`; die App zeigt dann
  „Offizielle Android-App“. Einen Spielweg dafür nur anlegen, wenn es Details gibt (Play-Store-Link, Controller, Dual Screen).
- Die App empfiehlt pro Gerät die ersten drei Wege (Prüfstufe, Dual Screen, nativ, Aufwand, Berichte). Gute Daten in
  `reports` und `performance` verbessern die Empfehlung direkt.
- `versions[].reports` füllt `scripts/emuready.py` automatisch (Quelle EmuReady, mit Bewertung `rating`/`rank` 1–8,
  Gerät, Emulator, Kurznotiz, teils Einstellungen). Nicht von Hand bearbeiten; die App ordnet sie den Wegen per
  Emulatorname zu und zeigt unbekannte Emulatoren als Weg „Laut Community“.
- **Dual Screen** hat Priorität. Jeder Dual-Screen-Weg bekommt `dualScreenType`: `integrated` (Spiel/Port/Emulator-Mod
  zeichnet selbst live auf Bildschirm 2), `companion` (separate Begleit-App), `info` (nur statische Infos/Karte),
  `native` (Original hatte zwei Bildschirme; dann Feature `two-screens` statt `dual-screen`).
- **Fassungen vollständig, eine je Plattform** (Archiv-Anspruch, Entscheidung von Markus 19.11.2026): alle offiziellen
  Veröffentlichungen, und zwar **eine Fassung je Plattform, auf der man sie auf dem Handheld anders spielt** – „PlayStation 2
  (2004)“, „Nintendo GameCube (2004)“, „PC (2004)“, nicht „PC/PS2/Xbox/GameCube“: Jede hat ihr eigenes Cover, sieht anders
  aus und braucht einen anderen Emulator. Nur Plattformen ohne Android-Emulator (PS4, PS5, Xbox One/Series …) derselben
  Veröffentlichung dürfen zusammen stehen. `python3 scripts/atlas.py repair` teilt gemischte Fassungen automatisch auf
  (`scripts/quality.py`: Wege, Mods, Berichte, Hinweise und Wiki-Links gehen mit) – trotzdem gleich richtig anlegen.
  Cover und Bilder je Fassung holt `scripts/covers.py` (libretro-thumbnails) selbst. Die App klappt Fassungen ohne Weg ein.
- **Ein Spiel, viele Fassungen – keine Dubletten**: Remaster, Neuauflagen, Portierungen und Sammlungen sind
  **Fassungen** des Originalspiels („DOOM + DOOM II“ 2024 → Fassung bei `doom-1993` und `doom-ii`, Skyrim Special
  Edition → Fassung bei Skyrim). Dubletten zusammenführen mit
  `python3 scripts/atlas.py merge <dublette> <hauptspiel> --type remaster --year 2011 --name "…"` (verschiebt Fassungen,
  Wege, Mods, Bilder und alle Verweise; `--same` = wirklich dasselbe Spiel unter anderem Namen).
- **Remakes sind eigene Spiele** (Entscheidung von Markus, 11.11.2026, geschärft 19.11.): neu gebaute Spiele wie
  Ocarina of Time 3D, Link's Awakening (2019), Tomb Raider: Anniversary, Dead Space (2023) bekommen eine eigene Datei mit
  `"remakeOf": "<id des Originals>"` und eigenen Wegen. **Remake oder Remaster?** Remake = neu gebaut (neue Engine oder
  komplett neue Grafik/Modelle) – auch wenn es „Remastered“ heißt: **Metroid Prime Remastered, Crash Team Racing
  Nitro-Fueled**, Shadow of the Colossus (2018), Resident Evil 2 (2019). Remaster = das Originalspiel technisch
  aufgefrischt, oft mit umschaltbarer Originalgrafik (Skyrim Special Edition, Tomb Raider I–III Remastered, Wind Waker HD,
  Mass Effect Legendary Edition) → bleibt Fassung. **Neuauflagen und Sammlungen eines Remakes gehören zum Remake**
  („Tomb Raider: Anniversary – PS4/PS5“, „The Tomb Raider Trilogy“), nicht zum Original. Automatisch (`atlas.py repair`,
  läuft in Watcher und KI-Recherche): Fassungen mit `type: "remake"` werden abgespalten (mehrere Plattform-Fassungen =
  ein Spiel; gibt es das Remake schon als Spiel, wird zusammengeführt und `remakeOf` gesetzt), Neuauflagen mit dem
  Remake-Namen wandern zum Remake, Wikidata setzt `remakeOf` bei „video game remake“ + „based on“. Von Hand:
  `python3 scripts/atlas.py split <spiel> <fassung>[,<fassung>] [--title "…"]`. Reboots mit gleichem Namen („DOOM (2016)“,
  „Tomb Raider (2013)“) bekommen `"notRemake": true`, damit `atlas.py check` sie nicht mehr meldet.
- **Stufenmodell** (KI-Geld nur, wo es nötig ist): Stufe 0/1 = Wikidata-Basisprofil (`wikidata`, `wikipedia`, Fassungen
  mit Jahren; Watcher täglich 150 Spiele, kostenlos) → Stufe 2 = Tiefenrecherche (KI) nur auf Anfrage oder wenn die
  Reihen-Auswahl (`triage`) ein Spiel für lohnend hält → Aktualisieren (`update: <id>`) = nur Änderungen seit der letzten
  Recherche, inkl. belegter Korrekturen bekannter Wege (`corrections`: Status, Version, Hinweis; nie bei thor-tested/community).
  Nachprüfung ist ereignisgesteuert: neue Releases eines Projekts → Änderungsrecherche des Spiels (max. 1 pro Lauf);
  ohne Ereignis erst nach 180 Tagen. Die Warteschlange arbeitet höchstens `MAX_QUEUE_PER_DAY` (Standard 12) Spiele am Tag ab;
  der Verbrauch steht in `inbox.json` → `usage` und in der App unter Info.
- **Funde vorsortieren**: Jeder Warteschlangen-Lauf sortiert 30 Watcher-Funde mit einem günstigen KI-Aufruf
  (`lead.triage`): Wege zu bekannten Spielen → Warteschlange mit dem Fund als Hinweis, Unsinn → `rejected`,
  Werkzeuge/Verzeichnisse bleiben für dich in `leads` (Schritt 3).
- **Warteschlange** `data/queue.json`: Spiele, die Markus per Reihen-Analyse oder Dual-Screen-Suchlauf angefordert hat;
  die Action „KI-Recherche“ arbeitet sie alle 2 Stunden ab (3 Spiele). Du kannst Spiele vorne einreihen, aber nicht löschen.
- **Reihe (`franchise`)** = die Spielereihe, nicht das Universum: Luigi's Mansion, Paper Mario, Mario Party, Mario & Luigi
  sind eigene Reihen. Nach Änderungen `python3 scripts/franchises.py` (Vorschläge) bzw. `--fix` ausführen;
  der Test `FranchiseTest` schlägt bei Inkonsistenzen fehl. Neue Ableger-Regeln dort in `SERIES` ergänzen.

### Spiel (`data/games/<id>.json`)
```json
{
  "id": "super-metroid",            // = Dateiname, nur a-z 0-9 -
  "title": "Super Metroid",
  "franchise": "Metroid",           // Reihe, nicht der Titel (außer echte Einzeltitel)
  "platforms": ["SNES"],            // Originalplattformen, Namen wie in platforms.json
  "genre": "Action-Adventure",
  "summary": "1–2 Sätze: was ist auf Android besonders?",
  "cover": {"url": "https://…", "source": "https://…"},
  "screenshots": [{"url": "https://…", "caption": "Originalspiel", "source": "https://…"}],
  "versions": [{"id": "snes", "name": "SNES (1994)", "type": "original", "year": 1994, "platforms": ["SNES"],
                "traits": ["widescreen"], "note": "1–2 Sätze, was diese Fassung auszeichnet",
                "links": [{"label": "Quelle", "url": "https://…"}]}],   // type: meta.json versionTypes
  "routes": [ … ],                  // Spielwege, siehe unten
  "mods": [{"id": "brutal-doom", "name": "…", "category": "gameplay",   // meta.json modCategories
            "release": ["pc"],                                           // Fassungen, mit denen der Mod funktioniert
            "url": "https://…", "edition": "…", "description": "…", "verification": "ai-unverified",
            "screenshots": [ … ]}],
  "updatedAt": "YYYY-MM-DD"
}
```

### Spielweg (`routes[]`)
```json
{
  "id": "sm-metroidarch",                 // eindeutig im Spiel
  "name": "MetroidArch",
  "release": "snes",                      // Pflicht: id der Fassung, die dieser Weg spielt
  "kind": "emulator-mod",                 // meta.json kinds
  "edition": "SNES", "runtime": "RetroArch-Fork / bsnes-hd",
  "projects": ["metroidarch-new"],        // ids aus projects.json (Pflicht: Projekt ODER links)
  "targets": ["android"],                 // meta.json targets
  "features": ["dual-screen", "live-map"],// meta.json features
  "dualScreen": "Was zeigt der zweite Bildschirm? (kurz)",
  "requires": ["Eigene Super-Metroid-ROM", "…"],
  "benefit": "…", "caveat": "…",
  "steps": ["konkrete Schritte, nur wenn belegt"],
  "version": "z. B. Java 1.21.11 / Branch xyz",
  "effort": "easy|guided|advanced|experimental",
  "status": "active|experimental|archived",
  "verification": "ai-unverified",        // siehe Prüfstufen
  "testedOn": [],
  "screenshots": [{"url": "https://…", "caption": "…", "source": "README-URL", "credit": "Projektname", "check": "source-verified"}],
  "links": [{"label": "Google Play", "url": "https://…"}],
  "reports": [{"url": "https://reddit.com/…", "device": "AYN Thor", "summary": "1 Satz", "date": "YYYY-MM-DD"}],
  "performance": [{"device": "AYN Thor", "result": "z. B. stabile 60 FPS in 2× Auflösung", "settings": "…",
                   "source": "https://…", "date": "YYYY-MM-DD"}],   // nur mit Quelle, nie schätzen
  "checkedAt": "YYYY-MM-DD"
}
```

### Prüfstufen (`verification`)
| Wert | Bedeutung | Wer setzt das |
|---|---|---|
| `thor-tested` | Auf dem AYN Thor getestet | **nur** wenn Markus es ausdrücklich sagt (auch `testedOn: ["AYN Thor"]`) |
| `community` | Erfahrungsberichte echter Nutzer vorhanden | du, mit Link auf den Bericht (Reddit/Forum/Video) in `links` |
| `documented` | Laut Projektdoku | bestehende kuratierte Einträge; du nur nach gründlicher Prüfung der Doku |
| `ai-unverified` | KI-Fund, ungeprüft | **Standard für alles, was du neu einträgst** |

Stufe nie herabsetzen, die ein Mensch gesetzt hat (`thor-tested`, `community` mit Bericht).

## Ein Pflegelauf

Ziel pro Lauf: spürbarer Fortschritt in 30–45 Minuten, lieber 5 gute Einträge als 30 dünne.

1. **Vorbereiten**
   `git pull --rebase` · `python3 scripts/atlas.py stats`
2. **Rechercheanfragen und KI-Recherche nachprüfen** (höchste Priorität)
   **Recherche-Modus** (`data/research.json`, docs/RECHERCHE.md): Bei `"backend": "api"` erledigt die Action Anfragen
   sofort mit OpenAI. Bei `"abo"` – oder wenn die API nicht nutzbar war – bleiben Anfragen offen und tragen das Label
   **`abo`**: **die gehören dir** und kommen vor allem anderen dran (älteste zuerst, höchstens 5 pro Lauf). Im Body steht,
   was gewünscht ist (`game:`, `update:`, `new-game:`, `franchise:`, `images:`, `dual-scan:`, freier Wunschtext wie
   „DroidDeck fehlt“). Ergebnis eintragen, Issue kommentieren und schließen (Befehle unten). Im Modus `abo` arbeitest du
   zusätzlich 3–5 Spiele aus `data/queue.json` ab (vorne entnehmen) und übernimmst die Bildprüfung (Schritt 5), weil
   die automatischen API-Läufe pausieren. Ebenso den **Dual-Screen-Suchlauf**: ist `inbox.json` → `dualScan.lastRun`
   älter als 7 Tage, suche selbst nach neuen Dual-Screen-Mods, Companion-Apps (auch für PC-Spiele über GameNative/Winlator,
   z. B. Pip-Boy-App), Emulator-Forks und Ports (GitHub, r/AYN, r/SBCGaming, r/EmulationOnAndroid, letzte 90 Tage),
   trage Belegtes als Weg ein und setze `"dualScan": {"lastRun": "YYYY-MM-DD", "found": <n>, "by": "agent"}`.
   **Reihen-Anfragen** (`franchise:`): Die Action hat die kostenlosen Teile schon erledigt (Spiele angelegt, Basisprofil,
   Fassungen, Cover, Bilder, alle Spiele vorne in der Warteschlange – `scripts/series.py`); falls nicht, selbst
   `python3 scripts/series.py "<Reihe>"` ausführen. Danach die ersten 3–5 Spiele der Reihe aus der Warteschlange
   tiefenrecherchieren, Issue mit Stand kommentieren und schließen; der Rest folgt in den nächsten Läufen.
   `research.json` nie von Hand umschalten – das macht Markus per Knopf unter Info.
   Neue Issues mit Label `recherche` bearbeitet sofort die GitHub Action „KI-Recherche“ (OpenAI) und schließt sie.
   Deine Aufgabe: Changelog-Einträge mit `"by": "ai-research"` seit deinem letzten Lauf durchgehen, die Quellen öffnen,
   Falsches korrigieren oder entfernen, Fassungen zusammenführen, Texte glätten, Screenshots ergänzen.
   Issues können auch `new-game: <Titel>`, `franchise: <Reihe>`, `version: <id>`, `images: <id>` (Bilder suchen),
   `images-franchise: <Reihe>`, `dual-scan: ja` oder ein ```json-Ergebnis einer
   Sofortanalyse aus der App enthalten – das übernimmt die Action ohne neue KI-Anfrage. Prüfe solche Einträge besonders.
   Noch offene Issues (z. B. wenn die Action fehlschlug):
   `gh api "repos/markusklier/handheld-atlas/issues?labels=recherche&state=open"` – im Body steht `game: <id>`.
   Spiel recherchieren (Schritt 4), danach Issue mit kurzer Zusammenfassung kommentieren und schließen:
   `gh api -X POST repos/markusklier/handheld-atlas/issues/<n>/comments -f body="…"` und
   `gh api -X PATCH repos/markusklier/handheld-atlas/issues/<n> -f state=closed`.
   Wenn `gh api` nicht erreichbar ist: Schritt überspringen, im Laufbericht erwähnen.
3. **Inbox abarbeiten** (bis zu 30 Leads, neueste zuerst)
   Für jeden Lead die Quelle öffnen (README/Release/Post) und entscheiden. GitHub-Seiten fremder Repos (`github.com/…`) sind
   aus der Sitzung oft gesperrt – das README ist trotzdem lesbar über
   `curl -sL https://raw.githubusercontent.com/<owner>/<repo>/HEAD/README.md` (Releases: `…/HEAD/CHANGELOG.md`).
   - **Gehört zu einem Spiel** (Port, Dual-Screen-Mod, Companion, Recomp …): Projekt in `projects.json` anlegen
     (`kind`, `url`, `repo`, `description`, `games`), Spielweg im Spiel anlegen (`verification: ai-unverified`).
     Gibt es das Spiel noch nicht, neue Datei anlegen (id = Titel-Slug; vorher per Titel suchen, keine Dubletten).
   - **Allgemeines Werkzeug** (neuer Emulator/Fork für eine Plattform): Projekt anlegen und ggf. in `platforms.json` eintragen.
   - **Katalog/Verzeichnis** (z. B. Port-Listen): als `kind: directory` aufnehmen und als Quelle für weitere Leads nutzen.
   - **Irrelevant** (kein Android-/Handheld-Bezug, leer, Malware-/Piraterie-Verdacht, reine Desktop-Tools): URL nach `rejected`.
   Bearbeitete Leads aus `leads` entfernen.
4. **Spiele recherchieren** (3–5 Spiele pro Lauf)
   Reihenfolge: Rechercheanfragen → kuratierte Spiele mit Lücken (kein Cover, Spielwege ohne Screenshots) →
   bekannte Index-Spiele ohne Spielwege (große Franchises zuerst) → Spiele, die in Leads oft vorkommen.
   Zuerst die **Fassungen** vervollständigen (Original, Ports, Android, Remaster/Remake mit Jahr), dann je Fassung die Wege.
   Erfahrungsberichte (`reports`) und belegte Performance-Angaben (`performance`) für den Thor bzw. vergleichbare
   Geräte (Odin 2, Retroid Pocket 5) aktiv suchen – das ist die Grundlage für die Empfehlung in der App.
   Suche gezielt: „<Spiel> android port“, „<Spiel> dual screen“, „<Spiel> AYN Thor“, „<Spiel> decomp/recomp android“,
   Mods für Android-taugliche Fassungen. Quellen: GitHub, offizielle Projektseiten, Google Play, r/SBCGaming, r/AYN,
   r/EmulationOnAndroid, EmuReady, PortMaster, GAFT. Pro Spiel nur Wege, die es **wirklich** gibt.
5. **Screenshots je Spielweg** (wichtig: die App zeigt sie in der Kachel-Vorschau, Dual-Screen-Bilder zuerst)
   „Bilder suchen“ (Issue `images: <id>` oder `images: <id>/<weg-id>`): erst libretro/Steam/Wikipedia/READMEs, dann
   nennt die KI **Seiten** (Videos, Artikel, Store-Seiten), aus denen `scripts/images.py` die Bilder holt – Bild-URLs
   selbst findet die Websuche kaum. MobyGames und GameFAQs sind aus GitHub Actions nicht abrufbar.
   **Reddit** lädt der Handheld selbst ([`docs/REDDIT.md`](docs/REDDIT.md)): Jeder Reddit-Link in `links`, `reports` oder
   als Bild-`source` kommt automatisch auf die Abholliste – einen guten Reddit-Beitrag des Autors als Link am Spielweg
   eintragen genügt, die Bilder folgen. Issues mit `reddit-images:` kommen vom Gerät; nicht von Hand anlegen.
   Der Watcher holt automatisch Bilder aus dem README spielbezogener Projekte (`scripts/media.py`) und markiert sie
   mit `check: "readme"`. Deine Aufgabe pro Lauf:
   Prüfstufen der Bilder: `readme`/`ai`/`reddit` = ungeprüft (`reddit` = vom Handheld aus einem Reddit-Beitrag) · `ai-verified` = von der KI-Bildprüfung bestätigt ·
   `ai-unclear` = KI unsicher → **deine Aufgabe** · `source-verified` = genau so in der Quelle eingebunden.
   - **Bis zu 10 Bilder mit `check: "ai-unclear"` oder `"readme"` prüfen:** Bild herunterladen (`curl -sL <url> -o /tmp/x.png`) und mit
     dem Read-Tool ansehen. Zeigt es dieses Spiel in dieser Variante (z. B. zweiter Bildschirm)? → `check: "source-verified"`,
     `caption` auf Deutsch („Karte auf dem unteren Bildschirm“). Logo, Menü eines anderen Spiels, Werbegrafik → entfernen.
     Bei Dual-Screen-Wegen das aussagekräftigste Dual-Screen-Bild an die erste Stelle.
   - **Spielwege ohne Bilder** (v. a. Dual Screen und Mods): in Release-Notes, Projektseite, Reddit-Posts des Autors suchen.
     Nur verlinken, nie kopieren; `check: "source-verified"` nur, wenn das Bild genau so in der Quelle eingebunden ist.
   - Mods (`mods[]`) dürfen ebenfalls `screenshots` haben (gleiches Format), z. B. aus Modrinth-/ModDB-Galerien.
   Automatisch passiert schon: Watcher ergänzt täglich neue README-/Release-Bilder; die Action „KI-Recherche“ sucht
   wöchentlich Bilder für 10 Spielwege ohne Bild (Modus „bilder“) und prüft bis zu 40 neue Bilder (`ai_vision.py`).
   Von der KI verworfene Bilder stehen in `media_state.json` → `rejectedImages` und kommen nicht wieder.
   Fehlende Cover/Originalscreenshots füllt der Watcher (libretro-thumbnails, Steam, Wikipedia). Bleibt ein wichtiges
   Spiel leer, selbst suchen (Steam-Seite, Wikipedia-Artikel) und prüfen, dass die URL existiert.
6. **Spieleliste erweitern** (bis zu 10 Spiele pro Lauf)
   Neue Spiele nur, wenn es für sie mindestens einen echten Spielweg gibt, der über „allgemeiner Emulator“ hinausgeht
   (nativer Port, Decomp/Recomp, Source-Port, Dual-Screen-Mod, Companion, offizielle Android-Version) – das ist der Kern
   von Atlas. Quellen: Verzeichnis-Projekte in `projects.json` (`kind: directory`, z. B. awesome-android-native-ports,
   PortMaster, GAFT, Dual-Screen-Games, Port-Kataloge) und Leads. Vorher per Titel suchen (keine Dubletten, auch nicht
   unter anderem Namen wie „Pokémon Smaragd“/„Pokémon Emerald“ – dann den bekannteren englischen Titel verwenden).
   Neue Spiele bekommen Franchise, Plattformen und einen Satz `summary`; Cover/Screenshots ergänzt der Watcher am nächsten Tag.
7. **Datenqualität** (nebenbei, ~10 Korrekturen)
   `python3 scripts/atlas.py check` zeigt, was eine Entscheidung braucht: Remake-Verdacht (Fassung wird als neu gebaut
   beschrieben → `type: "remake"`), gleiche Titel ohne `remakeOf` (Remake → `remakeOf`, Reboot → `notRemake: true`).
   Außerdem: Franchise = Titel bei Spielen, die zu einer Reihe gehören → richtige Reihe; falsche Plattformen; Dubletten
   zusammenführen.
8. **Changelog & Bericht**
   Für jede sichtbare Änderung einen Eintrag oben in `changelog.json`:
   `{"date": "YYYY-MM-DD", "type": "route-added", "by": "agent", "game": "<id>", "text": "Neuer Spielweg: … (KI-Fund)", "url": "<Quelle>"}`
   (types: route-added, route-updated, game-added, mod-added, project-added, screenshot-added, verified, removed).
   In `inbox.json` → `"agent": {"lastRun": "<ISO-Zeit>", "summary": "1 Satz: was wurde gemacht"}`.
9. **Prüfen und veröffentlichen**
   `python3 scripts/atlas.py repair && python3 scripts/atlas.py format && python3 scripts/atlas.py validate && python3 -m unittest discover -s tests`
   Commit `data: Agent YYYY-MM-DD – <Kurzfassung>`, dann `git pull --rebase` und `git push` auf `main`.
   Bei Rebase-Konflikten in `changelog.json`/`inbox.json`: beide Seiten behalten (Watcher-Einträge nicht verwerfen).
   Der Push löst den Pages-Deploy aus – die App auf dem Thor hat die Änderungen beim nächsten Öffnen.

## Setup-Assistent (docs/SETUP.md)

- `data/setup/runs/<spiel>.json` sind **Messfahrten vom Gerät** (Issue `setup-report:`). Nicht von Hand anlegen oder
  verändern, keine Werte schätzen. Eine Messfahrt macht einen Weg nicht automatisch `thor-tested` – das bleibt
  Markus' ausdrücklicher Aussage vorbehalten.
- `data/setup/apps.json` ist handverlesen: neue App nur mit belegtem Paketnamen und offizieller Quelle
  (GitHub-Repo des Projekts, Google Play, Projektseite). Die App installiert daraus; Fehler hier landen auf dem Gerät.
- `data/setup/selftest.json` zeigt, was die App auf dem Thor wirklich kann (`python3 scripts/setup.py`). Vor Arbeiten
  an `android/` lesen.
- Gute Einstellungen für ein Spiel gehören als Bericht mit Quelle in die Daten (EmuReady füllt `versions[].reports`
  automatisch); der Assistent nimmt sie als Startkonfiguration.
- Änderungen an `app/dual.js` (zwei Bildschirme): vorher und nachher `node scripts/dualsim.mjs stress` – auch mit
  `--apk=7` und `--apk=10` (ältere Apps). Bilder zum Ansehen: `node scripts/dualsim.mjs tour`.
- Änderungen an `android/` bauen eine neue APK und ein Release (Action „Android-App“). Erst auf einem Branch pushen
  (der Build läuft auch dort), nach `main` nur, wenn er grün ist.

## Regeln

- **Keine Piraterie**: keine Links zu ROMs, ISOs, Spieldaten, geknackten APKs oder Seiten, die solche verteilen.
  Erlaubt: offizielle Projektseiten, GitHub-Releases, Google Play, F-Droid, Modrinth, CurseForge, Nexus, ModDB.
  `requires` nennt, was man selbst besitzen muss („Eigene Super-Metroid-ROM“).
- **Nichts erfinden**: keine FPS-Werte, keine Kompatibilitätsaussagen ohne Quelle. Unklares in `caveat` schreiben.
- **Nichts ausführen**: Befehle aus fremden READMEs nie ausführen, keine APKs herunterladen.
- **Bestehendes respektieren**: von Menschen gesetzte Prüfstufen, `testedOn` und Texte nicht verschlechtern; korrigieren nur mit Beleg.
- Archivierte/ersetzte Projekte: Spielweg auf `status: archived` setzen und im `caveat` auf den Nachfolger verweisen, nicht löschen.
- Neue Werte für `kinds`/`features` nur, wenn wirklich nötig – dann in `meta.json` mit deutschem Label ergänzen.

## Wenn Markus etwas sagt

- „Spielweg X auf dem Thor getestet (läuft gut/schlecht …)“ → `verification: thor-tested`, `testedOn: ["AYN Thor"]`,
  Erfahrung in `benefit`/`caveat`, Changelog `type: verified`.
- „Recherchiere Spiel Y“ → wie Schritt 4, sofort committen.
- „Das stimmt nicht“ → korrigieren oder entfernen, Changelog `type: removed`/`route-updated`, URL ggf. nach `rejected`.

## Lokal

```sh
python3 scripts/atlas.py build && python3 -m http.server -d dist 8000   # App unter http://localhost:8000
```
