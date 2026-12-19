package com.pokedaisy.app.companion.i18n

/**
 * Mystery Dungeon's screens (companion/ui/PmdScreens.kt): TEAM, DUNGEON and the team's info. TEAM, MOVES, HP, Lv, ITEMS,
 * HELD ITEM, MONEY and NONE are other tables'.
 */
internal val trPmd: Map<String, Tr> = mapOf(
    "DUNGEON" to Tr(ja = "ダンジョン", fr = "DONJON", de = "DUNGEON", it = "DUNGEON", es = "MAZMORRA", br = "MASMORRA", pt = "MASMORRA", ko = "던전"),
    "BELLY" to Tr(ja = "おなか", fr = "VENTRE", de = "BAUCH", it = "PANCIA", es = "BARRIGA", br = "BARRIGA", pt = "BARRIGA", ko = "배"),
    "IQ" to Tr(ja = "かしこさ", fr = "QI", de = "IQ", it = "QI", es = "CI", br = "QI", pt = "QI", ko = "IQ"),
    "SAVINGS" to Tr(ja = "ちょきん", fr = "ÉPARGNE", de = "ERSPARTES", it = "RISPARMI", es = "AHORROS", br = "POUPANÇA", pt = "POUPANÇA", ko = "저금"),
    "RANK POINTS" to Tr(ja = "ランクポイント", fr = "POINTS DE RANG", de = "RANGPUNKTE", it = "PUNTI RANGO", es = "PUNTOS DE RANGO", br = "PONTOS DE RANK", pt = "PONTOS DE RANK", ko = "랭크 포인트"),
    "PLAY TIME" to Tr(ja = "プレイじかん", fr = "TEMPS", de = "SPIELZEIT", it = "TEMPO", es = "TIEMPO", br = "TEMPO", pt = "TEMPO", ko = "플레이"),
    "STAIRS" to Tr(ja = "かいだん", fr = "ESCALIER", de = "TREPPE", it = "SCALE", es = "ESCALERAS", br = "ESCADA", pt = "ESCADA", ko = "계단"),
    "RESCUE TEAM" to Tr(ja = "きゅうじょたい", fr = "ÉQUIPE DE SECOURS", de = "RETTUNGSTEAM", it = "SQUADRA DI SOCCORSO", es = "EQUIPO DE RESCATE", br = "EQUIPE DE RESGATE", pt = "EQUIPA DE RESGATE", ko = "구조대"),
    "Not in a dungeon" to Tr(ja = "ダンジョンの そとです", fr = "Pas dans un donjon", de = "Nicht in einem Dungeon", it = "Non sei in un dungeon", es = "No estás en una mazmorra", br = "Fora de uma masmorra", pt = "Fora de uma masmorra", ko = "던전 밖이에요"),
    "The floor map shows here in a dungeon." to Tr(ja = "ダンジョンでは ここに フロアの マップが でます", fr = "Dans un donjon, la carte de l'étage s'affiche ici.", de = "In einem Dungeon steht hier die Karte der Ebene.", it = "In un dungeon qui compare la mappa del piano.", es = "En una mazmorra, aquí sale el mapa del piso.", br = "Numa masmorra, o mapa do andar aparece aqui.", pt = "Numa masmorra, o mapa do piso aparece aqui.", ko = "던전에서는 여기에 층 지도가 나와요."),
    "JOBS" to Tr(ja = "しごと", fr = "MISSIONS", de = "AUFTRÄGE", it = "MISSIONI", es = "MISIONES", br = "MISSÕES", pt = "MISSÕES", ko = "의뢰"),
    "JOB LIST" to Tr(ja = "しごとリスト", fr = "LISTE DES MISSIONS", de = "AUFTRAGSLISTE", it = "LISTA MISSIONI", es = "LISTA DE MISIONES", br = "LISTA DE MISSÕES", pt = "LISTA DE MISSÕES", ko = "의뢰 목록"),
    "BULLETIN BOARD" to Tr(ja = "けいじばん", fr = "TABLEAU", de = "PINNWAND", it = "BACHECA", es = "TABLÓN", br = "MURAL", pt = "QUADRO", ko = "게시판"),
    "No jobs taken" to Tr(ja = "うけた しごとは ありません", fr = "Aucune mission acceptée", de = "Keine Aufträge angenommen", it = "Nessuna missione accettata", es = "No has aceptado misiones", br = "Nenhuma missão aceita", pt = "Nenhuma missão aceite", ko = "받은 의뢰가 없어요"),
    "Nothing posted" to Tr(ja = "なにも はられていません", fr = "Rien d'affiché", de = "Nichts ausgehängt", it = "Nessun annuncio", es = "No hay anuncios", br = "Nada no mural", pt = "Nada no quadro", ko = "게시물이 없어요"),
    "Rescue {0}" to Tr(ja = "{0}を たすける", fr = "Secourir {0}", de = "{0} retten", it = "Salvare {0}", es = "Rescatar a {0}", br = "Resgatar {0}", pt = "Resgatar {0}", ko = "구조: {0}"),
    "Escort to {0}" to Tr(ja = "{0}の ところへ つれていく", fr = "Escorter jusqu'à {0}", de = "Zu {0} begleiten", it = "Scortare da {0}", es = "Escoltar hasta {0}", br = "Escoltar até {0}", pt = "Escoltar até {0}", ko = "호위: {0}"),
    "Find {0}" to Tr(ja = "{0}を さがす", fr = "Trouver {0}", de = "{0} finden", it = "Trovare {0}", es = "Encontrar {0}", br = "Encontrar {0}", pt = "Encontrar {0}", ko = "찾기: {0}"),
    "Deliver {0}" to Tr(ja = "{0}を とどける", fr = "Livrer {0}", de = "{0} liefern", it = "Consegnare {0}", es = "Entregar {0}", br = "Entregar {0}", pt = "Entregar {0}", ko = "배달: {0}"),
    "Special job" to Tr(ja = "とくべつな しごと", fr = "Mission spéciale", de = "Sonderauftrag", it = "Missione speciale", es = "Misión especial", br = "Missão especial", pt = "Missão especial", ko = "특별 의뢰"),
    "OUTLAW BOARD" to Tr(ja = "おたずねものけいじばん", fr = "TABLEAU DES HORS-LA-LOI", de = "STECKBRIEFE", it = "BACHECA RICERCATI", es = "TABLÓN DE FORAJIDOS", br = "MURAL DE FORAS DA LEI", pt = "QUADRO DE FORAS DA LEI", ko = "현상수배 게시판"),
    "Explore with {0}" to Tr(ja = "{0}と たんけん", fr = "Explorer avec {0}", de = "Mit {0} erkunden", it = "Esplorare con {0}", es = "Explorar con {0}", br = "Explorar com {0}", pt = "Explorar com {0}", ko = "탐험: {0}"),
    "Arrest {0}" to Tr(ja = "{0}を つかまえる", fr = "Arrêter {0}", de = "{0} fassen", it = "Arrestare {0}", es = "Arrestar a {0}", br = "Prender {0}", pt = "Prender {0}", ko = "체포: {0}"),
    "Get {0} back" to Tr(ja = "{0}を とりかえす", fr = "Récupérer {0}", de = "{0} zurückholen", it = "Recuperare {0}", es = "Recuperar {0}", br = "Recuperar {0}", pt = "Recuperar {0}", ko = "되찾기: {0}"),
    "Challenge letter" to Tr(ja = "ちょうせんじょう", fr = "Lettre de défi", de = "Herausforderung", it = "Lettera di sfida", es = "Carta de desafío", br = "Carta de desafio", pt = "Carta de desafio", ko = "도전장"),
    "Treasure memo" to Tr(ja = "おたからメモ", fr = "Mémo de trésor", de = "Schatznotiz", it = "Nota del tesoro", es = "Nota del tesoro", br = "Nota do tesouro", pt = "Nota do tesouro", ko = "보물 메모"),
    "REWARD" to Tr(ja = "おれい", fr = "RÉCOMPENSE", de = "BELOHNUNG", it = "RICOMPENSA", es = "RECOMPENSA", br = "RECOMPENSA", pt = "RECOMPENSA", ko = "보수"),
    "Money" to Tr(ja = "おかね", fr = "Argent", de = "Geld", it = "Soldi", es = "Dinero", br = "Dinheiro", pt = "Dinheiro", ko = "돈"),
    "Friend area" to Tr(ja = "なかまエリア", fr = "Zone amie", de = "Freundesgebiet", it = "Zona amici", es = "Zona amiga", br = "Área amiga", pt = "Área amiga", ko = "친구 에리어"),
    "Walk the floor to fill in its map." to Tr(ja = "あるくと マップが うまります", fr = "Explore l'étage pour remplir sa carte.", de = "Lauf durch die Ebene, um die Karte zu füllen.", it = "Esplora il piano per riempire la mappa.", es = "Recorre el piso para completar el mapa.", br = "Explore o andar para preencher o mapa.", pt = "Explora o piso para preencher o mapa.", ko = "층을 돌아다니면 지도가 채워져요."),
)
