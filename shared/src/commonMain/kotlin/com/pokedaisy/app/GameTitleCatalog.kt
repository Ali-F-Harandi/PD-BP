package com.pokedaisy.app

import com.pokedaisy.app.companion.data.EMERALD_LOCALIZED_CODES
import com.pokedaisy.app.companion.data.RETAIL_PORT_CODE_TITLES
import com.pokedaisy.app.companion.data.RETAIL_PORT_TITLES
import com.pokedaisy.app.companion.data.TelemetrySampler
import com.pokedaisy.app.companion.i18n.tr

/** Game names from known ROM identities and the labels shown when the host has only a filename. */
object GameTitleCatalog {
    /** Following Platinum v1.1.3: US Platinum rev 1 edited in place, its header saying rev 0 (docs/ROM_FEATURES.md note 76). */
    const val FOLLOWING_PLATINUM_V1_1_3_SHA1 = "dd58ec690676f3eb9b4ac8cf3bc40d1285f0f3c0"

    val BY_SHA1: Map<String, String> by lazy { RETAIL + HACKS + RETAIL_PORT_TITLES + NDS_PORT_TITLES }

    /** The DS language ports' own titles ([com.pokedaisy.app.companion.data.NDS_PORTS]). */
    private val NDS_PORT_TITLES: Map<String, String> by lazy {
        com.pokedaisy.app.companion.data.NDS_PORTS.associate { it.sha1 to it.title }
    }

    /** A retail cart's SHA-1 (any language and revision), not a hack's. */
    fun isRetail(sha1: String): Boolean = sha1 in RETAIL || sha1 in RETAIL_PORT_TITLES

    /** The DS carts [BY_SHA1] names (the website's ROM check reads DS carts by their header: compat.json's `ds`). */
    val NDS_SHA1S = setOf(
        "0862ec35b24de5c7e2dcb88c9eea0873110d755c", "4fcded0e2713dc03929845de631d0932ea2b5a37", "f8dc38ea20c17541a43b58c5e6d18c1732c7e582",
        "a46233d8b79a69ea87aa295a0efad5237d02841e", "99083bf15ec7c6b81b4ba241ee10abd9e80999ac",
        "13b6853aa93121069df1d17446d3ecb36872aecf", "576cdb7eec728c49aed85b9dd7e1e084ba1f08f9",
        "62f9ec7a412d06bd518f7dc065e4612812e327b9", "dba64620a959d5f69ed1cf3e43fcfcf2786d417e",
        "6ed98d446eb65861c71fc5f94bdc35691667f665", "a559da54839663d8f8f3f03382e5665a61873d22",
        "28f075915dd445cbfd902f1e1a94d5048b03a095", "e5db5b8f79e8ae819be7d60e9e1006221d80ffab",
        com.pokedaisy.app.companion.data.OriginHeartGold.V4_0_3_EN_RC8_SHA1,
        com.pokedaisy.app.companion.data.RenegadePlatinum.V1_3_0_SHA1,
        com.pokedaisy.app.companion.data.RenegadePlatinum.V1_2_0_SHA1,
        com.pokedaisy.app.companion.data.RenegadePlatinum.FOLLOWING_V1_2_0_SHA1,
        FOLLOWING_PLATINUM_V1_1_3_SHA1,
        com.pokedaisy.app.companion.data.RenegadePlatinum.FOLLOWING_FAIRY_V1_1_2_SHA1,
        *com.pokedaisy.app.companion.data.RenegadePlatinum.PLATINUM_REDUX_SHA1S.toTypedArray(),
        com.pokedaisy.app.companion.data.RenegadePlatinum.KAIZO_NIGHTMARE_SHA1,
        com.pokedaisy.app.companion.data.Black2Edition251.V2_1_SHA1,
        com.pokedaisy.app.companion.data.PmdSky.SHA1,
        com.pokedaisy.app.companion.data.PmdTd.TIME_SHA1,
        com.pokedaisy.app.companion.data.PmdTd.DARKNESS_SHA1,
        com.pokedaisy.app.companion.data.PmdTd.TIME_EU_SHA1,
        com.pokedaisy.app.companion.data.PmdTd.DARKNESS_EU_SHA1,
        com.pokedaisy.app.companion.data.Conquest.US_REV0_SHA1, com.pokedaisy.app.companion.data.Conquest.US_REV1_SHA1, com.pokedaisy.app.companion.data.Conquest.EU_SHA1,
        com.pokedaisy.app.companion.data.Conquest.EU_PADDED_SHA1, com.pokedaisy.app.companion.data.Conquest.JP_SHA1,
    ) + com.pokedaisy.app.companion.data.RenegadePlatinum.V1_3_0_PATCH_SHA1S + com.pokedaisy.app.companion.data.HeartfeltGold.SHA1S + com.pokedaisy.app.companion.data.HgReloaded.SHA1S +
        com.pokedaisy.app.companion.data.SacredGold.SACRED_GOLD_SHA1S + com.pokedaisy.app.companion.data.SacredGold.STORM_SILVER_SHA1S +
        com.pokedaisy.app.companion.data.Black2Redux.BLAZE_BLACK2_SHA1S + com.pokedaisy.app.companion.data.Black2Redux.VOLT_WHITE2_SHA1S +
        com.pokedaisy.app.companion.data.BlazeBlack.BLAZE_BLACK_SHA1S + com.pokedaisy.app.companion.data.BlazeBlack.VOLT_WHITE_SHA1S +
        com.pokedaisy.app.companion.data.BoundlessBlack2.V1_0_SHA1 + com.pokedaisy.app.companion.data.BoundlessBlack2.V1_0_8_SHA1 +
        com.pokedaisy.app.companion.data.BoundlessBlack2.V1_0_9_SHA1 + com.pokedaisy.app.companion.data.BoundlessBlack2.DEFINITIVE_SHA1 +
        com.pokedaisy.app.companion.data.BoundlessBlack2.DEFINITIVE_V1_0_9_3_SHA1 +
        com.pokedaisy.app.companion.data.BoundlessBlack2.OVERWORLD_SHA1 + com.pokedaisy.app.companion.data.BoundlessBlack2.V1_0_10_SHA1 + com.pokedaisy.app.companion.data.BoundlessBlack2.V1_1_0_SHA1 +
        com.pokedaisy.app.companion.data.BoundlessBlack2.DEFINITIVE_V1_1_0_SHA1 +
        com.pokedaisy.app.companion.data.NDS_PORTS.map { it.sha1 }

    private val RETAIL: Map<String, String> = mapOf(
        // Pokémon Mystery Dungeon (behind FeatureFlags.mysteryDungeon): Red Rescue Team (USA, Australia: pret's pmd-red; Europe);
        // Explorers of Sky (USA), Time / Darkness (USA, and Europe's five-language carts).
        com.pokedaisy.app.companion.data.PmdRed.SHA1 to "Pokémon Mystery Dungeon: Red Rescue Team",
        com.pokedaisy.app.companion.data.PmdRed.EU_SHA1 to "Pokémon Mystery Dungeon: Red Rescue Team",
        com.pokedaisy.app.companion.data.PmdSky.SHA1 to "Pokémon Mystery Dungeon: Explorers of Sky",
        com.pokedaisy.app.companion.data.PmdTd.TIME_SHA1 to "Pokémon Mystery Dungeon: Explorers of Time",
        com.pokedaisy.app.companion.data.PmdTd.DARKNESS_SHA1 to "Pokémon Mystery Dungeon: Explorers of Darkness",
        com.pokedaisy.app.companion.data.PmdTd.TIME_EU_SHA1 to "Pokémon Mystery Dungeon: Explorers of Time",
        com.pokedaisy.app.companion.data.PmdTd.DARKNESS_EU_SHA1 to "Pokémon Mystery Dungeon: Explorers of Darkness",
        // Pokémon Conquest: USA rev 0 and 1, Europe (and a dump of it padded differently), Japan.
        com.pokedaisy.app.companion.data.Conquest.US_REV0_SHA1 to "Pokémon Conquest",
        com.pokedaisy.app.companion.data.Conquest.US_REV1_SHA1 to "Pokémon Conquest",
        com.pokedaisy.app.companion.data.Conquest.EU_SHA1 to "Pokémon Conquest",
        com.pokedaisy.app.companion.data.Conquest.EU_PADDED_SHA1 to "Pokémon Conquest",
        com.pokedaisy.app.companion.data.Conquest.JP_SHA1 to "Pokémon + Nobunaga's Ambition",
        // Nintendo DS (USA): pret's pokeplatinum (rev 1) / pokeheartgold (both games).
        "0862ec35b24de5c7e2dcb88c9eea0873110d755c" to "Pokémon Platinum",
        "4fcded0e2713dc03929845de631d0932ea2b5a37" to "Pokémon HeartGold",
        "f8dc38ea20c17541a43b58c5e6d18c1732c7e582" to "Pokémon SoulSilver",
        // pret/pokediamond's builds (USA rev 5).
        "a46233d8b79a69ea87aa295a0efad5237d02841e" to "Pokémon Diamond",
        "99083bf15ec7c6b81b4ba241ee10abd9e80999ac" to "Pokémon Pearl",
        // German HeartGold / SoulSilver, rev 0 (the contributor's dumps; GitHub #349).
        "13b6853aa93121069df1d17446d3ecb36872aecf" to "Pokémon Goldene Edition HeartGold",
        "576cdb7eec728c49aed85b9dd7e1e084ba1f08f9" to "Pokémon Silberne Edition SoulSilver",
        "62f9ec7a412d06bd518f7dc065e4612812e327b9" to "Pokémon Version Platine",
        "dba64620a959d5f69ed1cf3e43fcfcf2786d417e" to "Pokémon Version Or HeartGold",
        "6ed98d446eb65861c71fc5f94bdc35691667f665" to "Pokémon Version Argent SoulSilver",
        "a559da54839663d8f8f3f03382e5665a61873d22" to "Pokémon Version Noire",
        "28f075915dd445cbfd902f1e1a94d5048b03a095" to "Pokémon Version Blanche",
        // Origin HeartGold v4.0.3, the English patch 1.0.0-rc8 on the US HeartGold (OriginHeartGold).
        com.pokedaisy.app.companion.data.OriginHeartGold.V4_0_3_EN_RC8_SHA1 to "Pokémon Origin HeartGold",
        // Renegade Platinum v1.3.0, retail Platinum (USA rev 1) edited in place (RenegadePlatinum).
        com.pokedaisy.app.companion.data.RenegadePlatinum.V1_3_0_SHA1 to "Pokémon Renegade Platinum",
        com.pokedaisy.app.companion.data.RenegadePlatinum.V1_2_0_SHA1 to "Pokémon Renegade Platinum",
        com.pokedaisy.app.companion.data.RenegadePlatinum.FOLLOWING_V1_2_0_SHA1 to "Pokémon Following Renegade Platinum",
        // Following Platinum v1.1.3 (Mikelan98 and AdAstra's), US Platinum rev 1 edited in place: it reads as Platinum.
        FOLLOWING_PLATINUM_V1_1_3_SHA1 to "Pokémon Following Platinum",
        // Its v1.1.2 Fairy Type build: Gen 6's types, read Renegade Platinum's way (RenegadePlatinum.FAIRY_CHART_OFFSET).
        com.pokedaisy.app.companion.data.RenegadePlatinum.FOLLOWING_FAIRY_V1_1_2_SHA1 to "Pokémon Following Platinum",
        // Platinum Redux v4.0 and its HC / TC6 builds (RenegadePlatinum's REDUX_*).
        com.pokedaisy.app.companion.data.RenegadePlatinum.PLATINUM_REDUX_V4_0_SHA1 to "Pokémon Platinum Redux",
        com.pokedaisy.app.companion.data.RenegadePlatinum.PLATINUM_REDUX_V4_0_HC_SHA1 to "Pokémon Platinum Redux",
        com.pokedaisy.app.companion.data.RenegadePlatinum.PLATINUM_REDUX_V4_0_TC6_SHA1 to "Pokémon Platinum Redux",
        // Platinum Kaizo's Nightmare build: US Platinum rev 1 edited in place under a code of its own (RenegadePlatinum's KAIZO_*).
        com.pokedaisy.app.companion.data.RenegadePlatinum.KAIZO_NIGHTMARE_SHA1 to "Pokémon Platinum Kaizo",
        // Black 2 251 Edition v2.1: Black 2 with the first two generations' species in its wild areas (Black2Edition251).
        com.pokedaisy.app.companion.data.Black2Edition251.V2_1_SHA1 to "Pokémon Black 2 251 Edition",
    ) + com.pokedaisy.app.companion.data.RETAIL_LOOK_TITLES + com.pokedaisy.app.companion.data.RenegadePlatinum.V1_3_0_PATCH_SHA1S.associateWith { "Pokémon Renegade Platinum" } +
        // Heartfelt Gold v1.0.15 (and its Zoomed In patch): hg-engine over the US HeartGold (HeartfeltGold).
        com.pokedaisy.app.companion.data.HeartfeltGold.SHA1S.associateWith { "Pokémon Heartfelt Gold" } +
        // HG Reloaded v0.9.6.4: hg-engine over the US HeartGold too (HgReloaded).
        com.pokedaisy.app.companion.data.HgReloaded.SHA1S.associateWith { "Pokémon HG Reloaded" } +
        // Sacred Gold / Storm Silver v1.05 (Complete, and Sacred Gold's Classic): Drayano's, edited in place (SacredGold).
        com.pokedaisy.app.companion.data.SacredGold.SACRED_GOLD_SHA1S.associateWith { "Pokémon Sacred Gold" } +
        com.pokedaisy.app.companion.data.SacredGold.STORM_SILVER_SHA1S.associateWith { "Pokémon Storm Silver" } +
        // Blaze Black 2 / Volt White 2 Redux v1.4.1 (and their Classic / EVless patches), Black 2 / White 2 edited in place (Black2Redux).
        com.pokedaisy.app.companion.data.Black2Redux.BLAZE_BLACK2_SHA1S.associateWith { "Pokémon Blaze Black 2 Redux" } +
        com.pokedaisy.app.companion.data.Black2Redux.VOLT_WHITE2_SHA1S.associateWith { "Pokémon Volt White 2 Redux" } +
        // Blaze Black / Volt White v3.1 (Clean and Full), Black / White edited in place (BlazeBlack).
        com.pokedaisy.app.companion.data.BlazeBlack.BLAZE_BLACK_SHA1S.associateWith { "Pokémon Blaze Black" } +
        com.pokedaisy.app.companion.data.BlazeBlack.VOLT_WHITE_SHA1S.associateWith { "Pokémon Volt White" } + mapOf(
        // Boundless Black 2 v1.0 .. v1.1.0: Black 2 edited in place under its own game code (BoundlessBlack2).
        com.pokedaisy.app.companion.data.BoundlessBlack2.V1_0_SHA1 to "Pokémon Boundless Black 2",
        com.pokedaisy.app.companion.data.BoundlessBlack2.V1_0_8_SHA1 to "Pokémon Boundless Black 2",
        com.pokedaisy.app.companion.data.BoundlessBlack2.V1_0_9_SHA1 to "Pokémon Boundless Black 2",
        com.pokedaisy.app.companion.data.BoundlessBlack2.DEFINITIVE_SHA1 to "Pokémon Boundless Black 2",
        com.pokedaisy.app.companion.data.BoundlessBlack2.DEFINITIVE_V1_0_9_3_SHA1 to "Pokémon Boundless Black 2",
        com.pokedaisy.app.companion.data.BoundlessBlack2.OVERWORLD_SHA1 to "Pokémon Boundless Black 2",
        com.pokedaisy.app.companion.data.BoundlessBlack2.V1_0_10_SHA1 to "Pokémon Boundless Black 2",
        com.pokedaisy.app.companion.data.BoundlessBlack2.V1_1_0_SHA1 to "Pokémon Boundless Black 2",
        com.pokedaisy.app.companion.data.BoundlessBlack2.DEFINITIVE_V1_1_0_SHA1 to "Pokémon Boundless Black 2",
        // Black and White (USA, Europe): the No-Intro dumps (no decomp builds them).
        "26ad0b9967aa279c4a266ee69f52b9b2332399a5" to "Pokémon Black",
        "bc696a0dfb448c7b3a8a206f0f8214411a039208" to "Pokémon White",
        // Black 2 and White 2 (USA, Europe): the No-Intro dumps.
        "e51e6dfb8678a3d19dcd2a10691b96a569ca0abb" to "Pokémon Black 2",
        "b5d7490be7b415b8f1e672a53e978a9cc667e56a" to "Pokémon White 2",
        // Japanese Black, the "5216" release: No-Intro's cart (gamedata/nds/ports.toml's IRBJ) with 512 bytes of overlay 12
        // changed, which nothing here reads; headless it ran screen for screen as the No-Intro cart on the same save.
        "e5db5b8f79e8ae819be7d60e9e1006221d80ffab" to "ポケットモンスター ブラック",
        // Game Boy (pret/pokeyellow's roms.sha1).
        "cc7d03262ebfaf2f06772c1a480c7d9d5f4a38e1" to "Pokémon Yellow",
        "42f3714eec6eca25200d42461ff08d57c98f6d1d" to "Pokémon Gelbe Edition",
        "0aceec0ef7aa2ca5aa831554598d91f61a925591" to "Pokémon Version Jaune",
        "05bb8e99f24d498613930949730afa8024e77d08" to "Pokémon Versione Gialla",
        "1dc242039218fba50928d1afb66b70565b6b9daf" to "Pokémon Edición Amarilla",
        // pret/pokered's roms.sha1 (Blue: the build stands in for the cart).
        "ea9bcae617fdf159b045185467ae58b2e4a48b9a" to "Pokémon Red",
        "d7037c83e1ae5b39bde3c30787637ba1d4c48ce2" to "Pokémon Blue",
        "87d523fe1a0c548db7c5477b451ddec1eb083c06" to "Pokémon Rote Edition",
        "20e72dc6f41493eee1fdd0cef54214e6c3389688" to "Pokémon Blaue Edition",
        "47a7622fa30e6402a3891fe65b3a930bf9bd7aec" to "Pokémon Version Rouge",
        "47faa910d0e073c600665bf9c83b6bd17babdf8a" to "Pokémon Version Bleue",
        "65b97cf8f2f1cff711a6d08c6c894c8ce65ce522" to "Pokémon Versione Rossa",
        "f69ed1a1332f04c24c7db899a09019bb045fa8b3" to "Pokémon Versione Blu",
        "fc17c5b904d551b1b908054ccd1c493f755f832a" to "Pokémon Edición Roja",
        "7715e7b133e8634df48918b9138374110212a108" to "Pokémon Edición Azul",
        // Game Boy Color (pret/pokecrystal's roms.sha1): rev 0, rev 1, Australia.
        "f4cd194bdee0d04ca4eac29e09b8e4e9d818c133" to "Pokémon Crystal",
        "f2f52230b536214ef7c9924f483392993e226cfb" to "Pokémon Crystal",
        "a0fc810f1d4e124434f7be2c989ab5b5892ddf36" to "Pokémon Crystal",
        // Germany.
        "accb584293ba056152f1fd908439b019017ff2fe" to "Pokémon Kristall",
        // France, Italy, Spain.
        "c055992b16b7399c687647725cdd1f4f13a2f75c" to "Pokémon Version Cristal",
        "6cee05e5b95beeae74b8365ad18ec4a07a8c4af8" to "Pokémon Versione Cristallo",
        "889a06fc0bb863666865aa69def0adf97945ac2a" to "Pokémon Edición Cristal",
        // pret/pokegold's roms.sha1.
        "d8b8a3600a465308c9953dfa04f0081c05bdcb94" to "Pokémon Gold",
        "49b163f7e57702bc939d642a18f591de55d92dae" to "Pokémon Silver",
        // Germany.
        "9254195d461ea942eaaa08cc4b83de3cf82aea0d" to "Pokémon Goldene Edition",
        "8ecc58d621faaedf2a934bd2583d527220df7bb9" to "Pokémon Silberne Edition",
        // France, Italy, Spain.
        "c147c0d8c2b71b7628a7233436f5c052b5b17081" to "Pokémon Version Or",
        "a4a7e8079b7a53e4d9ef43382bbb1090b9d45d1a" to "Pokémon Version Argent",
        "032608fe8947b627584a4a0eccc7bf9ad3588426" to "Pokémon Versione Oro",
        "c9eca9d0a837beb9137bb7d779e469c54e9f8d77" to "Pokémon Versione Argento",
        "162ea54c6a3cff374642e6dd842f9bffac847e7b" to "Pokémon Edición Oro",
        "05bd978ab2cb104b0aff3f696896e30885203a18" to "Pokémon Edición Plata",
    )

    /** Hacks (and the Game Boy ones): the library's HACK tag. */
    private val HACKS: Map<String, String> = mapOf(
        // Hacks - the versions Poller.kt's *_SHA1 constants pin.
        "b4776b82a4c7915d0fadeaa27e013523f99dfd94" to "Pokémon Unbound",
        "d5b1e77975fcda831e0e9a7b527906bf3f40ecd0" to "Pokémon Gaia",
        "964f951a0fdaf209e4ea1344883ef0d557bb3a80" to "Pokémon Radical Red",
        "8745ddbdbfadf6abaf66de4e9055923b62eb4668" to "Pokémon Odyssey",
        "00e70c0384a5f1698588034201fd5b849d3542e2" to "Pokémon Amethyst",
        "91291aade04b4b111cd03ae7b6e2ff460e1edd8a" to "Pokémon Amethyst",
        "b43db8fec159324f8eef63d779a19d618d30d3c1" to "Pokémon Amethyst",
        "3cbd5a2e72ce60cfae1e0c28d83e01f855c51537" to "Pokémon Celia's Stupid Romhack",
        "79ee6df0869c1773c8c6a5f764afc1f8d833d8bb" to "Pokémon Heart & Soul",
        TelemetrySampler.HEART_AND_SOUL_DE_SHA1 to "Pokémon Heart & Soul (Deutsch)",
        "7dcdc7e280bc4631487e13dd37e6e0cea04adea6" to "Pokémon Lazarus",
        "81bd0f4bfa1c04ab2c6faab1bddd10e8a390ea77" to "Pokémon R.O.W.E.",
        "7600af1fe08444c850c3c1227fd7dfd81336ae8e" to "Pokémon Emerald Rogue",
        "95a91a0863ed43dd17d6f4a99f70d592725dd6cc" to "Pokémon Emerald Rogue (Vanilla)",
        "3fa8e61ec1727cc51540c54677623f736a446e1b" to "Pokémon Too Many Types 2",
        "b9f4d332d30fc88c379f9e037f9eae3b2755ead4" to "Pokémon Emerald Seaglass",
        "ea5d369cc8a31cbf1cfacb7c9470ea670f08957b" to "Pokémon SoulGold",
        "805d880ee229fb6dc3ce03d7b03baf48f0d759d0" to "Pokémon SoulGold",
        "5d6a036260fdbde96f85b5c1b92d0256d3aebafb" to "Pokémon SoulGold",
        TelemetrySampler.SOULGOLD_V1_2_DE_ALPHA1_SHA1 to "Pokémon SoulGold (Deutsch Alpha 1)",
        "2be7c99aa473308debe1d03ff2015bab7d9addb5" to "Pokémon SoulGold",
        "32988f918ca09923466ae3bc5bbfe5f2a771c728" to "Pokémon SoulGold",
        "dacb6e40e7f572ddefd2dfa10e99c0da6835b062" to "Pokémon SoulGold",
        "e10105d8544469c6a11ca2cf510289981df3c3b0" to "Pokémon Glazed",
        "a7c4e34fafb53f2d5283eb6d43dad285c0dd40a8" to "Pokémon Emerald Kaizo",
        "2a15013b8f8729a903f3b467d6fbee5657a53870" to "Pokémon RiverTeal",
        "bfe52fb1b279792bc02aa5ebb7e162cb91435f4f" to "Pokémon Emerald, MWisBest's RTC + RNG fix",
        "cbd71af65ee3dcd53280a6a12014bfb11e8f626a" to "Pokémon Emerald Legacy",
        "1d20091c4d936f5eb122db8780554dd0829ffb63" to "Pokémon Emerald Imperium",
        "d0658315da1e8827f66f15c3d3a000fe747e163e" to "Pokémon Quetzal",
        "fe346b5b0eb022e3a103f81e7dcefba6f1dc542f" to "Pokémon Quetzal",
        "c108cec750a35775084c0806cc704d8abd1994e7" to "Pokémon Quetzal",
        TelemetrySampler.QUETZAL_V9_1_ALPHA_DE_V017_SHA1 to "Pokémon Quetzal (Deutsch v0.17)",
        "ff008b70b6f2b330da9ffa8a405fc951a9e54147" to "Pokémon Quetzal",
        "6806c7146aff457a4be85ef2030e9ddcdb17b665" to "Pokémon Quetzal",
        "b6542c7dbb40cf6ea96714a7a0e30cb468102861" to "Pokémon Quetzal",
        "f1035f615c13c46394a18fa99181c24c3cd15e12" to "Moemon Quetzal",
        "ae5d88bb823a8f9d0d07e8784da2376ff7c1ae43" to "Moemon Quetzal",
        "0ce2a880aa097f1dce4e1db8ee513d0e82d15859" to "Pokémon Unbound",
        "8114e0f81eb3581f699c74a5891c7b75a130269d" to "Pokémon Unbound",
        "e7573638cd25aa455b933090775de42338a0dcd7" to "Pokémon Unbound",
        // Its German translation, v2.1.3 and v2.0.0 (UNBOUND_V2_1_1_1_DE_SHA1, UNBOUND_V2_1_1_1_DE_V2_0_0_SHA1).
        "945c6532be1a1bc066b09f37055d8e112c2d685d" to "Pokémon Unbound",
        "8f47e43555917e33823d3f69efb1b765f9db0896" to "Pokémon Unbound",
        // Its other v1.25 build, with Legends Z-A's Mega Evolutions (UNBOUND_V2_1_1_1_ES_ZA_SHA1).
        "4f9d1c691828f62c227f9678eed92fe9d2c82905" to "Pokémon Unbound",
        // English v2.1.1.1 with the unofficial ZA Megas patch v1.2 (UNBOUND_V2_1_1_1_ZA_SHA1).
        "5a4354488753896608125d4dbdaa33451b1fbeb7" to "Pokémon Unbound",
        "7eca3ef1580e21b96027b721ecd3ba1aa36a6ea2" to "Pokémon Clover",
        "d2440fd6bae5a12dfc3cecc129b9bbff22d74b2e" to "Pokémon Elysium (Part A)",
        "71bf40178a1f5c69dc1c22099623434ba1e74318" to "Pokémon Elysium (Part B)",
        "32deb6855a9893d10a0bf8136c113de738b4c83a" to "Pokémon Phoenix Red",
        "9e8256086f1e41ac137ccd895444e93ee3fc4132" to "Pokémon Crystal Advance Redux",
        "b0d6b91356ee4d4c8f8c70020fe0352c391a12e2" to "Pokémon Rhythm",
        "6df2b5dcf6bcea936c643929146b336246c4a210" to "Pokémon Rhythm",
        "34d5478fd6d91e3081b7d46bfbbb7b68f47a10a0" to "Pokémon Rhythm",
        "4234507f92101a322aa5c0518a6aa1f1fe807832" to "Pokémon Oops All Eevees!",
        TelemetrySampler.SUPER_DARK_WORSHIP_V2_0_3_EN_SHA1 to "Pokémon Super Dark Worship",
        TelemetrySampler.AZOTH_BETA_33_EN_SHA1 to "Pokémon Azoth",
        TelemetrySampler.AZOTH_BETA_32_EN_SHA1 to "Pokémon Azoth",
        TelemetrySampler.FRLG_PLUS_V1_5_1_SHA1 to "Pokémon FireRed & LeafGreen+",
        TelemetrySampler.AZUL_AGUA_V1_4_BETA_SHA1 to "Pokémon Azul Agua",
        TelemetrySampler.FIRERED_REIGNITED_V2_19_5_SHA1 to "Pokémon FireRed Reignited",
        TelemetrySampler.PISCES_V1_5_4_SHA1 to "Pokémon Pisces",
        TelemetrySampler.PLATINUM_EMERALD_V0_52_1_SHA1 to "Pokémon Platinum Emerald",
        TelemetrySampler.PLATINUM_EMERALD_V0_54_8_SHA1 to "Pokémon Platinum Emerald",
        TelemetrySampler.SHIN_RED_V1_25_0_SHA1 to "Shin Pokémon Red",
        TelemetrySampler.SHIN_BLUE_V1_25_0_SHA1 to "Shin Pokémon Blue",
        "8bac897de515f88e6ce92d0712ce2c018a394b37" to "Pokémon Orange Islands",
        "d2e3800e69e44c9649c3d9a15dc1cd12c1d90501" to "Pokémon Orange Islands",
        "3b6c51d8fb6b513bdd01b7bda3ed8965bc985d58" to "Pokémon Ultra Violet",
        "033d05374ae34eb84fae62c693ca8f3da23dd1bd" to "Pokémon FireRed Rocket Edition",
        "1ee1557db1e4c2e0e94c6306efcc40506bc40cc9" to "Pokémon Ash Gray",
        "92ed82145c013069472153391c7aab1cfbf37b75" to "Pokémon Ash Gray Fork Bug Fix",
        "ab3bc012598d73dce965450df79893aeff97c834" to "Pokémon Modern Emerald",
        "8decf0571ba3f17d31c76168346e240a14e248ce" to "Pokémon Epsilon Emerald",
        "fec5d3190cf396fa21d4bed815f088289501a78d" to "Pokémon Epsilon Emerald",
        "879133929202eb7adf6bd130e0dcf233c89c85f9" to "Pokémon Epsilon Emerald",
        "1ee631faecf8aad1c7c12fe12cdb96d6e308a21b" to "Pokémon Epsilon Emerald",
        "5efff35296f6510b56400861514a03d5887e8fa7" to "Pokémon Epsilon Emerald",
        "5b38a681b6924ef3e0bb9f6cfbf22426c4c4e523" to "Pokémon Elite Redux",
        "2528d43021b28e71a11736cfbf2ae683100ffbc9" to "Pokémon Elite Redux",
        "2f3e17e55c6afe23da97ec0f96a067eeb142ad15" to "Pokémon Elite Redux",
        "40780347d0b4df6bf491eaf12603e5422caee677" to "Pokémon Team Rocket Edition: Dragonsden Version",
        "0d8bdaeeca0856175037a75679c1a2b73ad2b68a" to "Pokémon Team Rocket Edition 2026 (ES)",
        "32d9e438ab791a0477fffe9f1cca750cab5a4a80" to "Pokémon Team Rocket Edition 2026 (ES)",
        "ae1c4be9be8d706bb989602bc05731203d42860d" to "Pokémon Monomyth",
        "eb660caffbc26e1f09f86714d03af4c3eccd9e4d" to "Pokémon Monomyth",
        "742e62ffa5a8d607171fdb8477eb1f417dc36086" to "Pokémon Monomyth",
        "42ea70a45ab67dd4c4ed5629eff7f13404b7650d" to "Pokémon Crestfall",
        "75f4ba9cc8c1a8afd3dceaaa0b20c2984fec7e18" to "Pokémon Crestfall",
        TelemetrySampler.JOURNEY_V1_0_3_SHA1 to "Pokémon Journey",
        TelemetrySampler.JOURNEY_V1_0_4_SHA1 to "Pokémon Journey",
        TelemetrySampler.HOMESTEAD_V1_0_1_SHA1 to "Pokémon Homestead",
        TelemetrySampler.SUPER_EMERALD_V1_8_SHA1 to "Pokémon Super Emerald",
        TelemetrySampler.ROUGEROGUE_V1_0_2_SHA1 to "Pokémon RougeRogue",
        TelemetrySampler.LIGHT_AND_SHADOW_V2_0_4_SHA1 to "Pokémon Light and Shadow",
        TelemetrySampler.FIRE_OF_SKY_V1_0_3_SHA1 to "Pokémon Fire of Sky",
        TelemetrySampler.WILD_INDIGO_V1_0_2_SHA1 to "Pokémon Wild Indigo",
        TelemetrySampler.MERCURY_DE_B28_SHA1 to "Pokémon Mercury",
        "9c0100b78a76b1e71a14571239ff369cd8a6aeea" to "Pokémon Petalburg Dynasty",
        "0d2e71cb8302567d4bade87ffe4e75b67daedbbd" to "Pokémon Petalburg Dynasty",
        "60182b934d2e8eb3eef226a9bbc25e5df6becd4f" to "Pokémon Wishes of Tomorrow",
        "4a0eb6afb076aad32deadf8531da8dc8d2929cbf" to "Pokémon Wishes of Tomorrow",
        "0fb19d1d9ed68b550a4c1f562eaf0977d1007dbc" to "Pokémon Wishes of Tomorrow",
        "18624b59e398eb1406d236150bfac2c685e84c45" to "Pokémon Heart and Soul Legends",
        TelemetrySampler.HNS_LEGENDS_M8_1B_SHA1 to "Pokémon Heart and Soul Legends (M8.1b)",
        TelemetrySampler.HNS_LEGENDS_M9_17F_SHA1 to "Pokémon Heart and Soul Legends (M9.17f)",
        "2b0b608666cc2d553ce08d88fa76dce1fa577e51" to "Pokémon Ceruleum",
        "1e27af00f8969375428a4393faccc87eebb93dca" to "Pokémon Ceruleum",
        TelemetrySampler.GEN3_EVOLVED_V1_0_0_SHA1 to "Pokémon Generation 3 Evolved (v1.0.0)",
        "558de0902cc92f67d10f0524724a46a37afbe003" to "Pokémon Generation 3 Evolved",
        "35dd71e1831e39ca6ac5ec1f76a49eaab9812095" to "Pokémon Generation 3 Evolved",
        "26d9feea3e8dde937a6f43ebb24758e515be8a61" to "Pokémon Generation 3 Evolved",
        "118206eed741488cc99833be235dd5fdc51a9b3d" to "Pokémon Generation 3 Evolved",
        "3ea196b323a062dc61d9ae6880110299b20596c0" to "Pokémon Generation 3 Evolved",
        "8df1c9720842c668448d5ad880e9c48bb29d7200" to "Pokémon RecordKeepers",
        "20e91aecb3243eea7cd610659846f37062f5d709" to "Pokémon Dreamstone Mysteries",
        "aa5e1310d0f0cb192549f61b5b5b43afbd99971f" to "Pokémon Emerald Ex",
        "20dfaea1d5317cf95fe0b493208edce7d50b865f" to "Pokémon Ghost Grey",
        "74337272566a74625d6dedefe47d2d153eb48ec1" to "Pokémon Ghost Grey",
        "0dafc0116b74406a2df491e26ccb40dd362fb0b7" to "Pokémon Ghost Grey",
        "62bb900925118796fb963b7df92d02cb548c404e" to "Pokémon Let's Go Pikachu",
        "11f6ee3890a0aaeb95903471ec73413c846e86fc" to "Pokémon Let's Go Pikachu (Translation Only)",
        "4a41d539cbf6108cfe3344db5ba997fc5660d77d" to "Pokémon Let's Go Eevee",
        "5b6146adec1a30f88c565e8f555ab7a578825598" to "Pokémon Let's Go Eevee (Translation Only)",
        "afe4c8e0f9c7186860fcea5f25d8318f5d7929b9" to "Pokémon Sword and Shield Ultimate Plus",
        "daa2f89934d2c0447d5271dabeba86bfba04e1fd" to "Pokémon Sword and Shield Ultimate Plus",
        "4858cc3d7b335bb5eed553861d7a4a17bad9ce2c" to "Pokémon Sword and Shield Ultimate Plus",
        "932323d1fa3732d8673d1319fa86ed4df41087b9" to "Pokémon Sword and Shield Ultimate Plus",
        "be5033598e91d0e80fa93e551406f02a7876d7c2" to "Pokémon Recharged Yellow",
        "ac30d1ed80e75104a3fb92f71e2b9a51c26e80c8" to "Pokémon Recharged Yellow",
        "7d9fae6cf31c07bc7fa5cf7afe137ad5385cefb1" to "Pokémon Recharged Yellow",
        "ed60654d7525ba005bfc8f799bf0ecba2ef08a2e" to "Pokémon Recharged Yellow",
        "67f44fb4cdbb16c0d1a495ac219f2979b1e3005f" to "Pokémon Recharged Emerald",
        "56c9777215f5be627f7c3099e68985aefc10f2b7" to "Pokémon Recharged Emerald",
        "08b9c7903ae4c4e26d80ef945a90c004ae1e0ebb" to "Pokémon Recharged Emerald Rebalanced",
        "43dd208b23eade69aa3384301e934ecafbf6c2b3" to "Super Mariomon",
        "08d1c275c0ba4d559b33427292702d61ad49fb5c" to "Super Mariomon",
        "043512c2497871c018df606fb90ffbd4c81430f4" to "Super Mariomon",
        "c2ee8cc6b0a80bde0f4fb0d4a2e1fb984bccec77" to "Super Mariomon",
        "831fe0f97301f17b24a9cd4a64ef0520835c4dde" to "Super Mariomon",
        "06e79d12afa578db97c23c1f7ba771fe2f8fe905" to "Super Mariomon",
        "25f8840ecb58e584edf18ffde35f845e94f3f17c" to "Pokémon GS Chronicles",
        // Royal Sapphire v1.7: retail Sapphire rev 1 edited in place, under retail's own AXPE header.
        "c4e74c4adbf161bc1f8584298f0030fe5fa81f1d" to "Pokémon Royal Sapphire",
        // Light Platinum+: retail Ruby rev 0 edited in place, under retail's own AXVE header.
        "06efa7979977e0020f38787b62077d1e4e2a7cfc" to "Pokémon Light Platinum",
        // Its second build (a later release of the "+" patch).
        "a4dc4641d54b41bda3a89b6180a3d2cb86b3f24e" to "Pokémon Light Platinum",
        "ff84d28fd4facb4f137d5ab96864bbd6e238cbe2" to "Pokémon Light Platinum",
        // Crystal Clear: v2.5.11 and v2.6.0, each in Standard Colors and Color Filter.
        "a1c4da6b0057c98fe4ebea45d6812a484fc69abd" to "Pokémon Crystal Clear",
        "6fc677bf7a9db103cb9ee11ac08d26782e69ae41" to "Pokémon Crystal Clear",
        "84d5c4924c3f1f3fc690669148b7e392948fb23d" to "Pokémon Crystal Clear",
        "534876e4e4d0d79a82fef3bbe5bea11c40451727" to "Pokémon Crystal Clear",
        // Prism v0.95 build 254 (Hotfix 5).
        "752076692ae3387cf426ce5f51a98c6b60e8df6a" to "Pokémon Prism",
        "2ac87de42afc70ef6016805acb3b206644417f97" to "Pokémon Yellow Legacy",
        "74a6727e4406c35bc2d4f81347a5c5fdb8970663" to "Pokémon Crystal Legacy",
        "44a9b6063f2a18197d4aea662da3eab0612f3981" to "Pokémon Ambrosia",
        "d4bec2e218b5f215e8be0cc026a730bc6dca56ba" to "Pokémon Ambrosia",   // v3.2.0
        "2b66e7fab2d180f823ffc378bc854b1c51830fee" to "Pokémon Ambrosia",   // v3.2.2
        "e53be24cc2ec5baa65c560c753f0c85750d9962d" to "Pokémon Ambrosia",   // v3.2.2, the replaced release
        // Polished Crystal 3.3.0, 3.2.0 - 3.2.3: every official release build (normal, faithful, their debug builds).
        "fd653cd1cef00c167c58b61b90bf8944ce02dfa1" to "Pokémon Polished Crystal",
        "5784cacac6374bd09fbcc66ac62d6f4d39d00f15" to "Pokémon Polished Crystal",
        "0c79305c4c9f2ac7c1f7cd7ecdeaad0c58402d15" to "Pokémon Polished Crystal",
        "d40c0ff58d2a3327cc0253fcd6c7f36365cfd9c7" to "Pokémon Polished Crystal",
        "6930b48af5844d373e3c9130f26d6dd1084cf4ed" to "Pokémon Polished Crystal",
        "beb8b38280af59e9ef84be12684a6ecf09021c9b" to "Pokémon Polished Crystal",
        "79ebf9984eac8081f488d15a35a6c5d11b4f84e2" to "Pokémon Polished Crystal",
        "e55859484c5cda70e05daed59b14662e0a0f8eac" to "Pokémon Polished Crystal",
        "457d61dfc28a17388b87792595433ba20bd1c1ed" to "Pokémon Polished Crystal",
        "bea9804dc88a4ee370af62ff3139fdf1380277bf" to "Pokémon Polished Crystal",
        "9c13585eb34efdcd881c2e68f029b820bddf349d" to "Pokémon Polished Crystal",
        "11d461629363402fc15b5005ef51b8f44e726140" to "Pokémon Polished Crystal",
        "3ff091a8e94a0c031372b6f0275e12620fe3d766" to "Pokémon Polished Crystal",
        "e63b1e52a9f71c3948e3e7e515e9939d728fc679" to "Pokémon Polished Crystal",
        "666f8edfb9efd8c301adbc14d38ccfaae33a047d" to "Pokémon Polished Crystal",
        "b012f6d55c34c972778f5566e1cc910962dd7ab5" to "Pokémon Polished Crystal",
        "b5393eb27fec51970cc9186f36c34e94494bfd39" to "Pokémon Polished Crystal",
        "772858dd5a3e66dea4454d5f83b48c83d732ca69" to "Pokémon Polished Crystal",
        "c4bd263e58325c6c04c34462c1b4a37fba085e9c" to "Pokémon Polished Crystal",
        "c0a2c70d73ce68830a891ddd292300c90766acdd" to "Pokémon Polished Crystal",
        // PureRed / PureBlue v2.7.6 (Vortyne/pureRGB builds both byte for byte).
        "2e94d09c1e16a57eb079404c030f26fdeeac949d" to "Pokémon PureRed",
        // Pokémon Brown 6.1.2 / 6.0.1 (Koolboyman's Rijon, a Red hack: GEN1_BROWN).
        "24eeda80ee78fa214a6f4a85164a2492d2b017ad" to "Pokémon Brown",
        "a2fcbaeaeac0ca6ef13776147aeedba301775028" to "Pokémon Green (Translated)",
        "2d6d1f1a6010f578d67045802611a288ebd8748b" to "Pokémon Brown",
        "d419fe244fa17196f7df46ddab47c840e7573652" to "Pokémon PureBlue",
        TelemetrySampler.PURE_GREEN_V2_7_6_SHA1 to "Pokémon PureGreen",
        // v2.7.8 of the three.
        TelemetrySampler.PURE_RED_V2_7_8_SHA1 to "Pokémon PureRed",
        TelemetrySampler.PURE_BLUE_V2_7_8_SHA1 to "Pokémon PureBlue",
        TelemetrySampler.PURE_GREEN_V2_7_8_SHA1 to "Pokémon PureGreen",
        // Pokémon Red (Gen II Graphics V2.0)
        "ad1adc824456f593f5bdb4cbfeb0ec12b24abb6d" to "Pokémon Red (Gen II Graphics)",
        // Pokémon Yellow (Gen II Graphics V1.1)
        "8e3d5a2b508ad832b86ae1dea72dd6d646b634c0" to "Pokémon Yellow (Gen II Graphics)",
    )

    /** DS carts worth hashing (128 MB each, once per file): the DS games above. */
    private val NDS_CODES = setOf(
        "CPUE", "CPUF", "IPKE", "IPKD", "IPKF", "IPGE", "IPGD", "IPGF", "IRBO", "IRBF", "IRAO", "IRAF", "IREO", "IRDO", "IPKJ", "IMWE",
        "C2SE", "YFTE", "YFYE", "YFTP", "YFYP",   // Mystery Dungeon: Explorers of Sky / Time / Darkness
    ) + com.pokedaisy.app.companion.data.DsPorts.codes

    /** Only these games' ROMs (and Game Boy carts) are worth hashing: every entry above is one of them. */
    private val CODES = setOf("BPRE", "BPGE", "BPEE", "AXVE", "AXPE", "B24E", "B24P") + EMERALD_LOCALIZED_CODES +
        RETAIL_PORT_CODE_TITLES.keys + TelemetrySampler.HACK_GAME_CODES

    fun knowsGbaCode(code: String?): Boolean = code in CODES

    fun knowsDsCode(code: String?): Boolean = code in NDS_CODES

    fun knownHack(sha1: String): Boolean = sha1 in HACKS

    /** The English marker stored in Android's title cache for randomized retail carts. */
    private const val RANDOMIZED = " (Randomized)"

    fun randomizedTitle(retailSha1: String): String? = RETAIL[retailSha1]?.let { it + RANDOMIZED }

    /** A cart the library's RANDOMIZE made: retail's name for [retailSha1] when the catalog has it, else "Pokémon [game]". */
    fun randomizedTitle(retailSha1: String?, game: String): String = (retailSha1?.let { RETAIL[it] } ?: "Pokémon $game") + RANDOMIZED

    /** A cached title of a randomized game ([randomizedTitle]: UPR's or RANDOMIZE's). */
    fun isRandomizedTitle(title: String?): Boolean = title?.endsWith(RANDOMIZED) == true

    /** [title] in the app's language: a randomized cart's "(Randomized)" is translated, with its file's [seed] when it has one
     * (two randomized copies of one game are told apart by it in the library). */
    fun shown(title: String, seed: String? = null): String = when {
        !title.endsWith(RANDOMIZED) -> title
        seed != null -> tr("{0} (Randomized, seed {1})", title.removeSuffix(RANDOMIZED), seed)
        else -> tr("{0} (Randomized)", title.removeSuffix(RANDOMIZED))
    }

    /** The seed a randomized game's file is named with (RANDOMIZE's "... (seed 874812)", most randomizers' "seed 874812"). */
    fun seedIn(fileName: String): String? = SEED.find(fileName)?.groupValues?.get(1)
    private val SEED = Regex("""\bseed[ _-]?(\d{1,20})""", RegexOption.IGNORE_CASE)

    /** Callers provide their own archive-aware filename or direct cartridge filename. */
    fun label(
        fileName: () -> String,
        rename: String? = null,
        preferFileName: () -> Boolean = { false },
        recognized: () -> String? = { null },
    ): String = rename ?: if (preferFileName()) fileName() else recognized() ?: tidy(fileName())

    private val TAGS = Regex("""\s*[(\[][^)\]]*[)\]]""")
    private val NUMBERING = Regex("""^\d{1,5}\s*-\s+""")

    /**
     * A file name without its dump-set tags: "(USA, Europe)", "(Rev 1)", "(v1.3.1)",
     * "[!]", a leading "1636 - " release number, underscores for spaces. The whole
     * name back when nothing would be left.
     */
    fun tidy(name: String): String =
        name.replace('_', ' ')
            .replace(TAGS, "")
            .replace(NUMBERING, "")
            .replace(Regex("""\s+"""), " ")
            .trim().trimEnd('-', ' ')
            .ifEmpty { name }
}

/** The cartridge filename without its last extension. */
fun romFileStem(fileName: String): String = fileName.substringBeforeLast('.')
