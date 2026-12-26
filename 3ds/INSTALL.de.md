<!-- Made from docs/manual/translations/de/3ds.md by website/scripts/install-guides.mjs: edit that page, not this file. -->

# Auf einem Nintendo 3DS installieren

*Bring die Homebrew-App PokeDaisy Schritt für Schritt auf einen 3DS, füge deine Spiele und Speicherdateien hinzu und schalte den Ton ein.*

[English](INSTALL.md) · [日本語](INSTALL.ja.md) · [한국어](INSTALL.ko.md) · [Français](INSTALL.fr.md) · **Deutsch** · [Italiano](INSTALL.it.md) · [Español](INSTALL.es.md) · [Português (Brasil)](INSTALL.pt-br.md) · [Português (Portugal)](INSTALL.pt.md)

Auch auf der Website: https://pokedaisy.com/de/docs/3ds/

PokeDaisy läuft auch auf dem Nintendo 3DS, als Homebrew-App: Dein Spiel läuft auf dem oberen Bildschirm, und der Assistent wohnt auf dem Touchscreen, mit eigener Spielebibliothek, einem Spielstand-Editor und Tausch zwischen Speicherdateien. Diese Seite bringt dich von einer Konsole mit Custom Firmware bis zu deinem ersten Spiel.

> [!NOTE]
> Die 3DS-Version ist eine frühe Vorschau. Sie ist für den **New Nintendo 3DS, New Nintendo 3DS XL und New Nintendo 2DS XL** gemacht. Ein älterer 3DS, 3DS XL oder 2DS startet sie vielleicht, kann aber langsam laufen. Ihre Menüs sind vorerst auf Englisch.

![Die PokeDaisy-Bibliothek auf einem 3DS: das gewählte Spiel auf dem oberen Bildschirm, die Spieleliste auf dem Touchscreen](../docs/manual/shots/3ds-library.png "Die Bibliothek: oben das Spiel unter dem Cursor, unten deine Spiele")

## Was du brauchst

- **Einen 3DS mit Custom Firmware (Luma3DS) und dem Homebrew Launcher.** Falls deine Konsole das noch nicht hat, folge [3ds.hacks.guide](https://3ds.hacks.guide/). Das ist die Anleitung der Community, für jede Konsole und Systemversion aktuell gehalten, und sie richtet alles ein, was diese Seite braucht. Komm danach hierher zurück.
- **Die SD-Karte** und einen Computer, der sie lesen kann (oder eine FTP-App auf dem 3DS, wenn du die Karte nicht herausnehmen willst).
- **Deine eigenen Spiele.** PokeDaisy enthält keine Spiele. Nutze ROMs, die du selbst aus Modulen ausgelesen hast, die dir gehören: Dateien mit der Endung `.gba`, `.gb` oder `.gbc`.

## Schritt 1: die App holen

1. Öffne auf einem Computer die [Release-Seite von PokeDaisy](https://pokedaisy.com/#download-3ds).
2. Lade beim neuesten Release, das eine 3DS-Datei anbietet, `pokedaisy.3dsx` herunter.

## Schritt 2: auf die SD-Karte kopieren

1. Schalte den 3DS aus und stecke seine SD-Karte in deinen Computer.
2. Öffne den Ordner `3ds` ganz oben auf der Karte. Die Einrichtung der Custom Firmware hat ihn angelegt; fehlt er, lege ihn an.
3. Kopiere `pokedaisy.3dsx` hinein, sodass die Karte `sdmc:/3ds/pokedaisy.3dsx` enthält.

`sdmc:/` ist der Name, den der 3DS der obersten Ebene der SD-Karte gibt: Auf deinem Computer ist `sdmc:/3ds/` einfach der Ordner `3ds` auf der Karte.

> [!TIP]
> Du möchtest PokeDaisy lieber aus dem HOME-Menü starten? Jede Version enthält auch `pokedaisy.cia`. Öffne FBI auf dem 3DS (die Einrichtung der Custom Firmware hat es installiert), wähle **Remote Install**, dann **Scan QR Code**, und scanne den Code auf der [Seite der Version](https://pokedaisy.com/releases/latest#3ds). Oder kopiere `pokedaisy.cia` auf die SD-Karte und installiere es aus FBIs Liste **SD**. Die Schritte unten bleiben gleich, und du startest PokeDaisy über sein Symbol im HOME-Menü.

## Schritt 3: Spiele und Speicherdateien hinzufügen

1. Lege ganz oben auf der Karte einen Ordner `pokedaisy` an und darin einen Ordner `roms`: `sdmc:/pokedaisy/roms/`. (PokeDaisy legt beide beim ersten Start selbst an, falls du es lieber erst einmal startest.)
2. Kopiere deine Spiele nach `roms`. Unterordner sind in Ordnung (zum Beispiel `roms/gba/`). Entpacke die Spiele vorher: PokeDaisy liest auf dem 3DS nur lose Dateien mit der Endung `.gba`, `.gb` und `.gbc`. DS-Spiele kommen woanders hin: siehe den Abschnitt zu DS-Spielen weiter unten.
3. Du bringst eine Speicherdatei aus einem anderen Emulator mit? Lege sie in `roms` neben ihr Spiel, mit demselben Namen und `.sav` am Ende: `Pokemon Emerald.gba` liest `Pokemon Emerald.sav`. Eine RetroArch-Speicherdatei endet auf `.srm`: Benenne sie in `.sav` um. Behalte zur Sicherheit auch eine Kopie auf deinem Computer.

Ohne Speicherdatei beginnt das Spiel von vorn, und PokeDaisy legt seine `.sav` im selben Ordner an, sobald du im Spiel zum ersten Mal speicherst.

## Schritt 4: den Ton einschalten

3DS-Homebrew kann erst Ton abspielen, wenn die Sound-Firmware der Konsole auf die SD-Karte kopiert wurde. Das musst du nur einmal machen:

1. Stecke die SD-Karte wieder ein, schalte den 3DS ein, halte **L** gedrückt und drücke dann **Unten** auf dem Steuerkreuz und **SELECT**, um das Rosalina-Menü zu öffnen.
2. Wähle **Miscellaneous options**, dann **Dump DSP firmware**.
3. Drücke **B**, bis sich das Menü schließt.

Damit entsteht `sdmc:/3ds/dspfirm.cdc`. Ohne diese Datei laufen die Spiele stumm. Hast du das schon einmal für eine andere App gemacht, ist nichts zu tun.

## Schritt 5: PokeDaisy starten

1. Öffne den Homebrew Launcher. Auf einer Konsole, die mit 3ds.hacks.guide eingerichtet wurde, öffnet er sich über die Download-Spiel-App (Download Play).
2. Wähle **PokeDaisy** in der Liste.

Die Bibliothek öffnet sich: Der Touchscreen listet deine Spiele, und der obere Bildschirm zeigt das Spiel unter dem Cursor, mit deinem Spieler, deiner Spielzeit und deinem Team, sobald du es gespielt hast. Bewege dich mit dem Steuerkreuz oder tippe ein Spiel an, dann drücke **A** zum Spielen.

![Der erste Start der Bibliothek ohne Spiele: Der obere Bildschirm sagt, dass deine Spiele nach sdmc:/pokedaisy/roms/ gehören](../docs/manual/shots/3ds-library-empty.png "Noch keine Spiele: Die Bibliothek sagt, wohin sie gehören")

Zeigt die Bibliothek **No games yet**, prüfe, ob deine Spiele direkt in `sdmc:/pokedaisy/roms/` liegen und auf `.gba`, `.gb` oder `.gbc` enden.

## Zurechtfinden

| Taste | Was sie tut |
| --- | --- |
| **A** | Das Spiel unter dem Cursor spielen |
| **L** / **R** | Die Ansichten der Bibliothek wechseln: `ALL`, `RECENT`, `GBA`, `GB`, `HACKS`, `DS` |
| **SELECT** | Die nächste Seite: Spiele, `SAVE EDITOR`, `TRADE SAVES`, `SETTINGS` |
| **START** | PokeDaisy schließen und zum Homebrew Launcher zurückkehren |

Im Spiel sind die Tasten des GBA die gleichen Tasten des 3DS (das Schiebepad funktioniert wie das Steuerkreuz), und der Touchscreen ist der Assistent. Dazu noch:

| Taste | Was sie tut |
| --- | --- |
| **Y** | Das Schnellmenü: PC, `FLY`, dein Fahrrad, Spielstände, Vorspulen und mehr |
| **X** | Auf dem Feld die Tasten an den Assistenten geben (**X** noch einmal gibt sie dem Spiel zurück) |
| **ZR** | Vorspulen, solange du sie hältst (New 3DS) |
| **ZL** | Der vorige Tab des Assistenten (New 3DS) |

Während du vorspulst, hörst du das Spiel weiterhin, schneller abgespielt: Die Musik wird schneller und höher. Um in Stille vorzuspulen, stelle `FF MUSIC` in den `SETTINGS` des Assistenten auf `OFF`.

Um ein Spiel zu verlassen, nutze `CLOSE GAME` ganz unten in den `SETTINGS` des Assistenten. Die **HOME**-Taste und das Zuklappen der Konsole funktionieren auch.

Die Menüs gibt es auf Englisch, Französisch, Deutsch, Italienisch, Spanisch, Portugiesisch, Japanisch, Koreanisch und Chinesisch. `LANGUAGE` in den `SETTINGS` der Bibliothek (und ganz unten in denen des Assistenten) wählt eine aus; `AUTO` folgt der Sprache des Spiels, sonst der deines 3DS.

![Die SETTINGS-Seite der Bibliothek auf einem 3DS: VIEW, SORT, THEME, DARK MODE, SCREEN, ASPECT und der Ton](../docs/manual/shots/3ds-settings.png "Die SETTINGS der Bibliothek: Aussehen und Bildschirm für alle Spiele")

## Neben dem Spiel

Die meisten Größen unter `VIEW` lassen neben dem Spiel etwas Platz. `SETTINGS` > `SIDE BARS` legt fest, was dort steht: `DEFAULT` (weiß neben einem Game-Boy-Spiel, schwarz neben einem GBA-Spiel), `BLACK`, `WHITE`, `GRAY`, `THEME` (die Farbe deines Themas), `FLOWERS` (die Seite der Bibliothek) oder `GAME, BLURRED` (das Bild des Spiels, unscharf und abgedunkelt).

Wenn du den Platz nutzen willst, stell `HUD` > `LAYOUT` auf `WINGS`: Dein Team, eine Karte und die wilden Pokémon der Gegend oder im Kampf die Übersicht stehen dann um das Spiel herum. Mehr dazu unter [Wings](https://pokedaisy.com/docs/hud/#wings).

## Welche Spiele laufen

Jedes Game-Boy-, Game-Boy-Color- oder Game-Boy-Advance-Spiel läuft. Der Assistent liest die Spiele, die PokeDaisy auf Android kennt: FireRed, LeafGreen, Ruby, Sapphire und Emerald, Red, Blue, Yellow, Gold, Silver und Crystal sowie viele ROM-Hacks ([Unterstützte Spiele](https://pokedaisy.com/docs/supported-games/) hat die Liste). DS-Spiele laufen nicht in PokeDaisy selbst, aber einige erscheinen in der Bibliothek und starten über eine andere App: siehe den Abschnitt zu DS-Spielen weiter unten.

## DS-Spiele

Diamond, Pearl, Platinum, HeartGold, SoulSilver, Black, White, Black 2 und White 2 erscheinen in der Bibliothek unter `DS`, mit einer eigenen Seite. Die Seite liest Spiele auf Englisch, Französisch, Deutsch, Italienisch und Spanisch; ein japanisches oder koreanisches Spiel erscheint auch und `PLAY` startet es, aber seine Seite kann den Spielstand nicht lesen. PokeDaisy führt DS-Spiele nicht selbst aus: `PLAY` übergibt das Spiel an TWiLight Menu++, das schon auf deinem 3DS installiert sein muss, und das Spiel startet sofort, ohne Menü dazwischen.

1. Installiere TWiLight Menu++, falls noch nicht geschehen. [Die Anleitung dazu](https://wiki.ds-homebrew.com/twilightmenu/) deckt jede Konsole ab.
2. Kopiere die `.nds`-Datei des Spiels nach `sdmc:/roms/nds/`, den Ordner, in dem TWiLight Menu++ sucht. Sie erscheint beim nächsten Öffnen in der Bibliothek von PokeDaisy.
3. Wähle das Spiel aus und drücke **A**. Die Seite öffnet sich mit vier Tabs (**SELECT** oder die Tabs des Touchscreens wechseln sie):

| Tab | Was er zeigt |
| --- | --- |
| `PLAY` | Das Spiel, dein Trainer und ein `PLAY`-Knopf, der es in TWiLight Menu++ startet |
| `PARTY` | Dein Team: Symbole, Level, Gesundheit, getragene Items. **A** öffnet die Attacken eines Pokémon |
| `TRAINER` | Dein Name, deine ID, dein Geld, deine Spielzeit und deine Orden |
| `BOXES` | Alle PC-Boxen. **L** und **R** wechseln die Box, **A** öffnet ein Pokémon |

Die Seite liest den Spielstand so, wie er beim letzten Speichern im Spiel war, ein seitdem gefangenes Pokémon fehlt also, bis du speicherst. Es ist der Spielstand, den TWiLight Menu++ führt: eine `.sav` mit dem Namen des Spiels, in einem Ordner `saves` neben dem Spiel (oder direkt daneben). PokeDaisy liest ihn nur und ändert ihn nie. Namen, Attacken, Items und Symbole stammen aus deiner eigenen Spieldatei, und das Level eines Pokémon in einer Box wird aus seiner Erfahrung berechnet.

Gibt es noch keinen Spielstand, sagt die Seite das, und `PLAY` startet das Spiel trotzdem. Damit das Spiel startet, stellt PokeDaisy TWiLight Menu++ so ein, dass es dieses Spiel von selbst startet, und stellt jede geänderte Einstellung beim nächsten Öffnen von PokeDaisy wieder her. Vor der ersten Änderung behält es eine Kopie der Einstellungen von TWiLight Menu++, wie sie waren: `settings.ini.pokedaisy-backup` in `sdmc:/_nds/TWiLightMenu/`. Startet das Spiel nicht, nennt der obere Bildschirm den Grund, meistens, dass TWiLight Menu++ nicht installiert ist. Komm zu PokeDaisy so zurück, wie du es gestartet hast: über das HOME-Menü oder den Homebrew Launcher.

## Was wo auf der SD-Karte liegt

| Pfad | Was dort liegt |
| --- | --- |
| `sdmc:/3ds/pokedaisy.3dsx` | Die App |
| `sdmc:/3ds/dspfirm.cdc` | Die Sound-Firmware (Schritt 4) |
| `sdmc:/pokedaisy/roms/` | Deine Spiele und die `.sav` jedes Spiels daneben |
| `sdmc:/roms/nds/` | Deine DS-Spiele (und ihre Spielstände in `saves`) für TWiLight Menu++ |
| `sdmc:/_nds/TWiLightMenu/settings.ini.pokedaisy-backup` | Die Einstellungen von TWiLight Menu++, wie sie vor dem ersten DS-Spiel aus PokeDaisy waren |
| `sdmc:/pokedaisy/roms/pokedaisy-backups/` | Eine Kopie jeder Speicherdatei vor jedem Start, die neuesten 10 pro Spiel |
| `sdmc:/pokedaisy/states/` | Spielstände |
| `sdmc:/pokedaisy/cheats/` | Cheats, eine Datei pro Spiel |
| `sdmc:/pokedaisy/kits/` | Spiel-Kits: eine `.pdkit`-Datei für ein Spiel, das PokeDaisy noch nicht kennt ([Game kits](https://pokedaisy.com/docs/game-kits/)) |
| `sdmc:/pokedaisy/games/` | Was der Begleiter für jedes Spiel behält: seine eigenen Einstellungen, Shiny-Jagden und was er zeigen darf |
| `sdmc:/pokedaisy/settings.ini` | Deine Einstellungen |
| `sdmc:/pokedaisy/log.txt` | Was der letzte Start getan hat: Hänge die Datei an, wenn du einen Fehler meldest |

## Aktualisieren

Lade die neuere `pokedaisy.3dsx` herunter und kopiere sie über die alte in `sdmc:/3ds/`. Deine Spiele, Speicherdateien, Spielstände und Einstellungen liegen alle in `sdmc:/pokedaisy/` und bleiben, wie sie sind.

## Wenn etwas nicht klappt

- **Kein Ton:** `sdmc:/3ds/dspfirm.cdc` fehlt. Mach Schritt 4.
- **PokeDaisy fehlt im Homebrew Launcher:** Die Datei muss in `sdmc:/3ds/` liegen und auf `.3dsx` enden.
- **Ein Spiel fehlt in der Liste:** Es muss in `sdmc:/pokedaisy/roms/` oder einem Ordner darin liegen und darf nicht gepackt sein. Zwei gleichnamige Dateien in verschiedenen Ordnern erscheinen einmal.
- **Meine Speicherdatei wurde nicht geladen:** Sie braucht genau den Namen des Spiels mit `.sav` am Ende. Jeder Start kopiert die Speicherdatei zuerst nach `sdmc:/pokedaisy/roms/pokedaisy-backups/`, also liegt dort eine ältere Kopie, falls du sie brauchst.
- **Es läuft langsam:** Ein älterer 3DS oder 2DS ist langsamer als die New-Modelle. Lass in den `SETTINGS` der Bibliothek `VIEW` auf `SHARP 1.5x`, der leichtesten Ansicht: Die `EXPAND`-Ansichten zeichnen mehr von der Karte und fordern die Konsole stärker. Bei einem GBA-Spiel nutzt `GBA CORE` auf `AUTO` dort schon `GPSP`, einen experimentellen Kern, der auf diesen Modellen schneller ist.
- **Ein Spiel sagt, dass es nur mit gpSP läuft:** Ein älterer 3DS oder 2DS hat keinen Platz für ein ganzes großes Spiel, deshalb liest PokeDaisy es beim Spielen von der SD-Karte. Das kann nur `GPSP`. Die anderen Kerne starten dort Spiele bis 16 MB. Drück in der Bibliothek `X` auf dem Spiel und stell `GBA CORE` auf `AUTO`. Dein Spielstand im Spiel bleibt erhalten. Speicherstände, die du mit einem anderen Kern angelegt hast, bleiben auf der SD-Karte, aber `GPSP` kann sie nicht laden.
- **Das Spiel startet nicht:** Der obere Bildschirm zeigt den Grund und danach den Speicher deines 3DS. Wenn du uns schreibst, mach ein Foto der ganzen Meldung oder hänge `sdmc:/pokedaisy/log.txt` an.

Kommst du nicht weiter? [Sag uns Bescheid](https://pokedaisy.com/de/feedback/#bug) und hänge `sdmc:/pokedaisy/log.txt` an.
