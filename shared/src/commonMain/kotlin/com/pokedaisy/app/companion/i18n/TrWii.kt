package com.pokedaisy.app.companion.i18n

/**
 * Wii games (WiiGameActivity; behind FeatureFlags.wii, docs/plans/battle-revolution.md): what the game screen says when
 * the Wii Remote's hold changes, Battle Revolution's battle buttons (GIVE IN is its RUN: the localized games' own word).
 * THE GAME DIDN'T START is the PC games' table's.
 */
internal val trWii: Map<String, Tr> = mapOf(
    "WII REMOTE: SIDEWAYS" to Tr(ja = "Wiiリモコン: よこもち", fr = "TÉLÉCOMMANDE WII : À L'HORIZONTALE", de = "WII-FERNBEDIENUNG: QUER", it = "TELECOMANDO WII: IN ORIZZONTALE", es = "MANDO DE WII: EN HORIZONTAL", br = "CONTROLE WII: NA HORIZONTAL", pt = "COMANDO WII: NA HORIZONTAL", ko = "Wii 리모컨: 가로로"),
    "WII REMOTE: UPRIGHT" to Tr(ja = "Wiiリモコン: たてもち", fr = "TÉLÉCOMMANDE WII : À LA VERTICALE", de = "WII-FERNBEDIENUNG: AUFRECHT", it = "TELECOMANDO WII: IN VERTICALE", es = "MANDO DE WII: EN VERTICAL", br = "CONTROLE WII: NA VERTICAL", pt = "COMANDO WII: NA VERTICAL", ko = "Wii 리모컨: 세로로"),
    // WII KEYS (WiiKeysWindow): the player's own Wii's keys.bin, which a Wii disc needs (wii/WiiKeys.kt).
    "WII KEYS" to Tr(ja = "Wiiのキー", fr = "CLÉS WII", de = "WII-SCHLÜSSEL", it = "CHIAVI WII", es = "CLAVES DE WII", br = "CHAVES DO WII", pt = "CHAVES DA WII", ko = "Wii 키"),
    "PICK KEYS.BIN" to Tr(ja = "KEYS.BINをえらぶ", fr = "CHOISIR KEYS.BIN", de = "KEYS.BIN WÄHLEN", it = "SCEGLI KEYS.BIN", es = "ELEGIR KEYS.BIN", br = "ESCOLHER KEYS.BIN", pt = "ESCOLHER KEYS.BIN", ko = "KEYS.BIN 선택"),
    "A Wii disc is read with your own Wii's keys. Back up your Wii with BootMii and pick the keys.bin file it saved next to the backup. The app keeps it for every Wii game." to Tr(
        ja = "Wiiのディスクは あなたの Wiiの キーで よみこみます。BootMiiで Wiiを バックアップして となりに できた keys.binを えらんでください。すべての Wiiゲームで つかいます。",
        fr = "Un disque Wii se lit avec les clés de votre propre Wii. Sauvegardez votre Wii avec BootMii et choisissez le fichier keys.bin qu'il a créé à côté de la sauvegarde. L'app le garde pour tous les jeux Wii.",
        de = "Eine Wii-Disc wird mit den Schlüsseln deiner eigenen Wii gelesen. Sichere deine Wii mit BootMii und wähle die Datei keys.bin, die es neben der Sicherung gespeichert hat. Die App behält sie für jedes Wii-Spiel.",
        it = "Un disco Wii si legge con le chiavi della tua Wii. Fai il backup della tua Wii con BootMii e scegli il file keys.bin che ha salvato accanto al backup. L'app lo tiene per ogni gioco Wii.",
        es = "Un disco de Wii se lee con las claves de tu propia Wii. Haz una copia de tu Wii con BootMii y elige el archivo keys.bin que guardó junto a la copia. La app lo guarda para todos los juegos de Wii.",
        br = "Um disco de Wii é lido com as chaves do seu próprio Wii. Faça o backup do seu Wii com o BootMii e escolha o arquivo keys.bin que ele salvou ao lado do backup. O app guarda ele para todos os jogos de Wii.",
        pt = "Um disco da Wii é lido com as chaves da tua própria Wii. Faz a cópia de segurança da tua Wii com o BootMii e escolhe o ficheiro keys.bin que ele guardou ao lado da cópia. A app guarda-o para todos os jogos da Wii.",
        ko = "Wii 디스크는 내 Wii의 키로 읽어요. BootMii로 Wii를 백업하고 백업 옆에 저장된 keys.bin 파일을 골라 주세요. 모든 Wii 게임에 써요.",
    ),
    "That file isn't a keys.bin: BootMii's is exactly 1 KB." to Tr(
        ja = "その ファイルは keys.binでは ありません。BootMiiの keys.binは ちょうど 1 KBです。",
        fr = "Ce fichier n'est pas un keys.bin : celui de BootMii fait exactement 1 Ko.",
        de = "Diese Datei ist keine keys.bin: Die von BootMii ist genau 1 KB groß.",
        it = "Questo file non è un keys.bin: quello di BootMii è esattamente 1 KB.",
        es = "Ese archivo no es un keys.bin: el de BootMii ocupa exactamente 1 KB.",
        br = "Esse arquivo não é um keys.bin: o do BootMii tem exatamente 1 KB.",
        pt = "Esse ficheiro não é um keys.bin: o do BootMii tem exatamente 1 KB.",
        ko = "이 파일은 keys.bin이 아니에요. BootMii의 keys.bin은 정확히 1 KB예요.",
    ),
    "These aren't a retail Wii's keys. Pick the keys.bin from your own Wii's BootMii backup." to Tr(
        ja = "せいひんばんの Wiiの キーでは ありません。あなたの Wiiの BootMii バックアップの keys.binを えらんでください。",
        fr = "Ce ne sont pas les clés d'une Wii du commerce. Choisissez le keys.bin de la sauvegarde BootMii de votre propre Wii.",
        de = "Das sind nicht die Schlüssel einer Wii aus dem Handel. Wähle die keys.bin aus der BootMii-Sicherung deiner eigenen Wii.",
        it = "Queste non sono le chiavi di una Wii in commercio. Scegli il keys.bin del backup BootMii della tua Wii.",
        es = "Estas no son las claves de una Wii comercial. Elige el keys.bin de la copia de BootMii de tu propia Wii.",
        br = "Essas não são as chaves de um Wii comercial. Escolha o keys.bin do backup do BootMii do seu próprio Wii.",
        pt = "Estas não são as chaves de uma Wii comercial. Escolhe o keys.bin da cópia do BootMii da tua própria Wii.",
        ko = "판매용 Wii의 키가 아니에요. 내 Wii의 BootMii 백업에 있는 keys.bin을 골라 주세요.",
    ),
    "Couldn't read that file." to Tr(ja = "その ファイルを よみこめませんでした。", fr = "Impossible de lire ce fichier.", de = "Die Datei konnte nicht gelesen werden.", it = "Impossibile leggere il file.", es = "No se pudo leer el archivo.", br = "Não deu para ler o arquivo.", pt = "Não foi possível ler o ficheiro.", ko = "파일을 읽을 수 없어요."),
    "GIVE IN" to Tr(ja = "こうさん", fr = "ABANDON", de = "AUFGEBEN", it = "ARRENDITI", es = "RENDIRSE", br = "DESISTIR", pt = "DESISTIR", ko = "항복"),
)
