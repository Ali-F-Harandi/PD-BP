<!-- Made from docs/manual/translations/it/3ds.md by website/scripts/install-guides.mjs: edit that page, not this file. -->

# Installare su Nintendo 3DS

*Installa l'app homebrew PokeDaisy su un 3DS passo dopo passo, aggiungi i tuoi giochi e i salvataggi e attiva l'audio.*

[English](INSTALL.md) · [日本語](INSTALL.ja.md) · [한국어](INSTALL.ko.md) · [Français](INSTALL.fr.md) · [Deutsch](INSTALL.de.md) · **Italiano** · [Español](INSTALL.es.md) · [Português (Brasil)](INSTALL.pt-br.md) · [Português (Portugal)](INSTALL.pt.md)

Anche sul sito: https://pokedaisy.com/it/docs/3ds/

PokeDaisy funziona anche su Nintendo 3DS, come app homebrew: il gioco gira sullo schermo superiore e il compagno vive sul touch screen, con una sua libreria di giochi, un editor dei salvataggi e gli scambi tra salvataggi. Questa pagina ti accompagna da una console con firmware personalizzato fino al tuo primo gioco.

> [!NOTE]
> La versione 3DS è un'anteprima. È fatta per **New Nintendo 3DS, New Nintendo 3DS XL e New Nintendo 2DS XL**. Un Nintendo 3DS, 3DS XL o 2DS originale può avviarla, ma potrebbe andare lento. I suoi menu per ora sono in inglese.

![La libreria di PokeDaisy su 3DS: il gioco scelto sullo schermo superiore, l'elenco dei giochi sul touch screen](../docs/manual/shots/3ds-library.png "La libreria: sopra il gioco sotto il cursore, sotto i tuoi giochi")

## Cosa ti serve

- **Un 3DS con firmware personalizzato (Luma3DS) e l'Homebrew Launcher.** Se la tua console non li ha ancora, segui [3ds.hacks.guide](https://3ds.hacks.guide/). È la guida della community, aggiornata per ogni console e versione del sistema, e prepara tutto quello che serve a questa pagina. Torna qui quando hai finito.
- **La scheda SD** e un computer che la legga (o un'app FTP sul 3DS, se preferisci non togliere la scheda).
- **I tuoi giochi.** PokeDaisy non contiene giochi. Usa ROM che hai estratto tu dalle cartucce che possiedi: file `.gba`, `.gb` o `.gbc`.

## Passo 1: scarica l'app

1. Su un computer, apri la [pagina delle versioni di PokeDaisy](https://pokedaisy.com/#download-3ds).
2. Nella versione più recente che ha un file per 3DS, scarica `pokedaisy.3dsx`.

## Passo 2: copiala sulla scheda SD

1. Spegni il 3DS e inserisci la sua scheda SD nel computer.
2. Apri la cartella `3ds` nella radice della scheda. L'ha creata l'installazione del firmware personalizzato; se non c'è, creala.
3. Copia lì dentro `pokedaisy.3dsx`, così sulla scheda c'è `sdmc:/3ds/pokedaisy.3dsx`.

`sdmc:/` è il nome che il 3DS dà alla radice della scheda SD: sul tuo computer, `sdmc:/3ds/` è semplicemente la cartella `3ds` della scheda.

> [!TIP]
> Preferisci avviare PokeDaisy dal menu HOME? Ogni versione ha anche `pokedaisy.cia`. Apri FBI sul 3DS (l'ha installato la configurazione del firmware personalizzato), scegli **Remote Install**, poi **Scan QR Code**, e inquadra il codice sulla [pagina della versione](https://pokedaisy.com/releases/latest#3ds). Oppure copia `pokedaisy.cia` sulla scheda SD e installalo dall'elenco **SD** di FBI. I passaggi qui sotto restano gli stessi, e avvii PokeDaisy dalla sua icona nel menu HOME.

## Passo 3: aggiungi i giochi e i salvataggi

1. Nella radice della scheda crea una cartella `pokedaisy` e, al suo interno, una cartella `roms`: `sdmc:/pokedaisy/roms/`. (PokeDaisy le crea entrambe la prima volta che parte, se preferisci avviarlo prima una volta.)
2. Copia i tuoi giochi in `roms`. Vanno bene anche le sottocartelle (per esempio `roms/gba/`). Estrai prima i giochi dagli archivi: su 3DS PokeDaisy legge solo file `.gba`, `.gb` e `.gbc` non compressi. I giochi DS vanno altrove: vedi la sezione sui giochi DS più sotto.
3. Porti un salvataggio da un altro emulatore? Mettilo in `roms` accanto al suo gioco, con lo stesso nome e `.sav` alla fine: `Pokemon Emerald.gba` legge `Pokemon Emerald.sav`. Un salvataggio di RetroArch finisce con `.srm`: rinominalo in `.sav`. Tieni anche una copia del salvataggio sul computer, non si sa mai.

Senza salvataggio il gioco parte da zero, e PokeDaisy crea il suo `.sav` nella stessa cartella la prima volta che salvi nel gioco.

## Passo 4: attiva l'audio

Le app homebrew per 3DS possono riprodurre l'audio solo dopo che il firmware audio della console è stato copiato sulla scheda SD. Va fatto una volta sola:

1. Rimetti la scheda SD, accendi il 3DS, tieni premuto **L**, poi premi **Giù** sulla pulsantiera di comando e **SELECT** per aprire il menu Rosalina.
2. Scegli **Miscellaneous options**, poi **Dump DSP firmware**.
3. Premi **B** finché il menu non si chiude.

Così viene scritto `sdmc:/3ds/dspfirm.cdc`. Senza, i giochi girano senza audio. Se l'hai già fatto per un'altra app, non devi fare niente.

## Passo 5: avvia PokeDaisy

1. Apri l'Homebrew Launcher. Su una console preparata con 3ds.hacks.guide si apre dall'app del gioco in download (Download Play).
2. Scegli **PokeDaisy** nell'elenco.

Si apre la libreria: il touch screen elenca i tuoi giochi e lo schermo superiore mostra quello sotto il cursore, con il tuo giocatore, il tempo di gioco e la squadra dopo che ci hai giocato. Muoviti con la pulsantiera di comando o tocca un gioco, poi premi **A** per giocare.

![Il primo avvio della libreria senza giochi: lo schermo superiore dice di mettere i giochi in sdmc:/pokedaisy/roms/](../docs/manual/shots/3ds-library-empty.png "Ancora nessun gioco: la libreria ti dice dove metterli")

Se la libreria dice **No games yet**, controlla che i giochi siano direttamente in `sdmc:/pokedaisy/roms/` e finiscano con `.gba`, `.gb` o `.gbc`.

## Orientarsi

| Pulsante | Cosa fa |
| --- | --- |
| **A** | Gioca al gioco sotto il cursore |
| **L** / **R** | Cambia la vista della libreria: `ALL`, `RECENT`, `GBA`, `GB`, `HACKS`, `DS` |
| **SELECT** | La pagina successiva: giochi, `SAVE EDITOR`, `TRADE SAVES`, `SETTINGS` |
| **START** | Chiude PokeDaisy e torna all'Homebrew Launcher |

In gioco, i pulsanti del GBA sono gli stessi del 3DS (il pad scorrevole funziona come la pulsantiera di comando) e il touch screen è il compagno. Qualche altro:

| Pulsante | Cosa fa |
| --- | --- |
| **Y** | Il menu rapido: PC, `FLY`, la bici, gli stati salvati, l'avanti veloce e altro |
| **X** | Sul campo, passa i pulsanti al compagno (**X** di nuovo li ridà al gioco) |
| **ZR** | Avanti veloce finché lo tieni premuto (New 3DS) |
| **ZL** | La scheda precedente del compagno (New 3DS) |

Mentre vai in avanti veloce, senti comunque il gioco, accelerato: la musica diventa più veloce e più acuta. Per andare avanti veloce in silenzio, imposta `FF MUSIC` nelle `SETTINGS` del compagno su `OFF`.

Per uscire da un gioco usa `CLOSE GAME` in fondo alle `SETTINGS` del compagno. Funzionano anche il pulsante **HOME** e la chiusura della console.

I menu sono in inglese, francese, tedesco, italiano, spagnolo, portoghese, giapponese, coreano e cinese. `LANGUAGE` nelle `SETTINGS` della raccolta (e in fondo a quelle del compagno) ne sceglie una; `AUTO` segue la lingua del gioco, altrimenti quella del tuo 3DS.

![La pagina SETTINGS della libreria su 3DS: VIEW, SORT, THEME, DARK MODE, SCREEN, ASPECT e l'audio](../docs/manual/shots/3ds-settings.png "Le SETTINGS della libreria: aspetto e schermo per tutti i giochi")

## Accanto al gioco

Quasi tutte le misure di `VIEW` lasciano un po' di spazio accanto al gioco. `SETTINGS` > `SIDE BARS` sceglie cosa lo riempie: `DEFAULT` (bianco accanto a un gioco Game Boy, nero accanto a uno GBA), `BLACK`, `WHITE`, `GRAY`, `THEME` (il colore del tuo tema), `FLOWERS` (la pagina della libreria) o `GAME, BLURRED` (l'immagine del gioco, sfocata e scurita).

Per usare quello spazio, metti `HUD` > `LAYOUT` su `WINGS`: la tua squadra, una mappa e i Pokémon selvatici della zona, o i dati della lotta, stanno intorno al gioco. Vedi [Wings](https://pokedaisy.com/docs/hud/#wings).

## Quali giochi funzionano

Funziona qualunque gioco Game Boy, Game Boy Color o Game Boy Advance. Il compagno legge i giochi che PokeDaisy conosce su Android: FireRed, LeafGreen, Ruby, Sapphire ed Emerald, Red, Blue, Yellow, Gold, Silver e Crystal, e tante ROM hack ([Giochi supportati](https://pokedaisy.com/docs/supported-games/) ha l'elenco). I giochi DS non girano dentro PokeDaisy, ma alcuni compaiono nella libreria e partono tramite un'altra app: vedi la sezione sui giochi DS più sotto.

## Giochi DS

Diamond, Pearl, Platinum, HeartGold, SoulSilver, Black, White, Black 2 e White 2 compaiono nella libreria sotto `DS`, con una pagina tutta loro. La pagina legge i giochi in inglese, francese, tedesco, italiano e spagnolo; un gioco giapponese o coreano compare lo stesso e `PLAY` lo avvia, ma la sua pagina non riesce a leggere il salvataggio. PokeDaisy non fa girare i giochi DS da solo: `PLAY` passa il gioco a TWiLight Menu++, che deve essere già installato sul tuo 3DS, e il gioco parte subito, senza menu in mezzo.

1. Installa TWiLight Menu++ se non l'hai già fatto. [La sua guida](https://wiki.ds-homebrew.com/twilightmenu/) copre ogni console.
2. Copia il file `.nds` del gioco in `sdmc:/roms/nds/`, la cartella dove cerca TWiLight Menu++. Compare nella libreria di PokeDaisy alla prossima apertura.
3. Selezionalo e premi **A**. La pagina si apre con quattro schede (**SELECT** o le schede del touch screen le cambiano):

| Scheda | Cosa mostra |
| --- | --- |
| `PLAY` | Il gioco, il tuo allenatore e un pulsante `PLAY` che lo avvia in TWiLight Menu++ |
| `PARTY` | La tua squadra: icone, livelli, salute, strumenti tenuti. **A** apre le mosse di un Pokémon |
| `TRAINER` | Il tuo nome, il tuo ID, i soldi, il tempo di gioco e le medaglie |
| `BOXES` | Tutti i box del PC. **L** e **R** cambiano box, **A** apre un Pokémon |

La pagina legge il salvataggio del gioco com'era l'ultima volta che hai salvato nel gioco, quindi un Pokémon catturato dopo non c'è finché non salvi. È il salvataggio che tiene TWiLight Menu++: un `.sav` con il nome del gioco, in una cartella `saves` accanto al gioco (o subito accanto). PokeDaisy lo legge soltanto e non lo modifica mai. Nomi, mosse, strumenti e icone vengono dal file del tuo gioco, e il livello di un Pokémon in un box si calcola dalla sua esperienza.

Senza salvataggio la pagina lo dice, e `PLAY` avvia comunque il gioco. Per avviare il gioco, PokeDaisy imposta TWiLight Menu++ perché avvii da solo questo gioco, e rimette a posto ogni impostazione cambiata alla prossima apertura di PokeDaisy. Prima della prima modifica tiene una copia delle impostazioni di TWiLight Menu++ com'erano: `settings.ini.pokedaisy-backup`, in `sdmc:/_nds/TWiLightMenu/`. Se il gioco non parte, lo schermo superiore dice perché, quasi sempre che TWiLight Menu++ non è installato. Torna a PokeDaisy come l'hai avviato, dal menu HOME o dall'Homebrew Launcher.

## Dove sono le cose sulla scheda SD

| Percorso | Cosa contiene |
| --- | --- |
| `sdmc:/3ds/pokedaisy.3dsx` | L'app |
| `sdmc:/3ds/dspfirm.cdc` | Il firmware audio (passo 4) |
| `sdmc:/pokedaisy/roms/` | I tuoi giochi, e il `.sav` di ogni gioco accanto |
| `sdmc:/roms/nds/` | I tuoi giochi DS (e i loro salvataggi, in `saves`), per TWiLight Menu++ |
| `sdmc:/_nds/TWiLightMenu/settings.ini.pokedaisy-backup` | Le impostazioni di TWiLight Menu++ com'erano prima del primo gioco DS avviato da PokeDaisy |
| `sdmc:/pokedaisy/roms/pokedaisy-backups/` | Una copia di ogni salvataggio prima di ogni avvio, le 10 più recenti per gioco |
| `sdmc:/pokedaisy/states/` | Gli stati salvati |
| `sdmc:/pokedaisy/cheats/` | I trucchi, un file per gioco |
| `sdmc:/pokedaisy/kits/` | I kit di gioco: un file `.pdkit` per un gioco che PokeDaisy non conosce ancora ([Game kits](https://pokedaisy.com/docs/game-kits/)) |
| `sdmc:/pokedaisy/games/` | Quello che il compagno tiene per ogni gioco: le sue impostazioni, le cacce ai cromatici e cosa può mostrare |
| `sdmc:/pokedaisy/settings.ini` | Le tue impostazioni |
| `sdmc:/pokedaisy/log.txt` | Cosa ha fatto l'ultimo avvio: allegalo quando segnali un bug |

## Aggiornare

Scarica il nuovo `pokedaisy.3dsx` e copialo sopra quello vecchio in `sdmc:/3ds/`. Giochi, salvataggi, stati e impostazioni stanno tutti in `sdmc:/pokedaisy/` e restano come sono.

## Se qualcosa non va

- **Niente audio:** manca `sdmc:/3ds/dspfirm.cdc`. Fai il passo 4.
- **PokeDaisy non è nell'Homebrew Launcher:** il file deve essere in `sdmc:/3ds/` e finire con `.3dsx`.
- **Un gioco non è nell'elenco:** deve stare in `sdmc:/pokedaisy/roms/` o in una cartella al suo interno, e non compresso. Due file con lo stesso nome in cartelle diverse compaiono una volta sola.
- **Il mio salvataggio non è stato caricato:** deve avere esattamente il nome del gioco con `.sav` alla fine. A ogni avvio il salvataggio viene prima copiato in `sdmc:/pokedaisy/roms/pokedaisy-backups/`, quindi lì trovi una copia più vecchia se ti serve.
- **Va lento:** un 3DS o 2DS originale è più lento dei modelli New. Nelle `SETTINGS` della libreria lascia `VIEW` su `SHARP 1.5x`, la vista più leggera: le viste `EXPAND` disegnano più mappa e chiedono di più alla console. Per un gioco GBA, `GBA CORE` su `AUTO` usa già `GPSP` su questi modelli, uno sperimentale e più veloce.
- **Un gioco dice che funziona solo con gpSP:** un 3DS o 2DS originale non ha spazio per un gioco grande intero, quindi PokeDaisy lo legge dalla scheda SD mentre giochi. Solo `GPSP` sa farlo. Gli altri core lì avviano giochi fino a 16 MB. Premi `X` sul gioco nella libreria e metti `GBA CORE` su `AUTO`. Il salvataggio fatto nel gioco resta valido. Gli stati salvati con un altro core restano sulla scheda SD, ma `GPSP` non può caricarli.
- **Il gioco non parte:** lo schermo superiore dice perché, seguito dalla memoria del tuo 3DS. Quando ci scrivi, fai una foto di tutto il messaggio o allega `sdmc:/pokedaisy/log.txt`.

Ancora bloccato? [Faccelo sapere](https://pokedaisy.com/it/feedback/#bug) e allega `sdmc:/pokedaisy/log.txt`.
