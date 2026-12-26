package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.WebCompanionControl
import com.pokedaisy.app.companion.i18n.tk

/** WEB COMPANION and, while it's on, COPY ITS ADDRESS with the address to type under it, on both screens' SETTINGS. */
fun webCompanionRows(control: WebCompanionControl = WebCompanionControl): List<SettingRow> {
    if (!control.supported) return emptyList()
    val host = control.host
    val address = control.address
    return listOfNotNull(
        SettingRow(
            tk("WEB COMPANION"), tk(if (address != null) "ON" else "OFF"), enabled = host != null,
            labelBadge = NewFeatures.badge(NewFeatures.WEB_COMPANION), alwaysSubtitle = host == null,
            subtitle = if (host == null) "Start a game first" else "The companion in a browser on your Wi-Fi",
        ) { host?.turn(address == null) },
        // Without its http://, which a browser adds: the code at its end has to fit the smallest screen.
        address?.let { SettingRow(tk("COPY ITS ADDRESS"), null, subtitle = it.removePrefix("http://"), alwaysSubtitle = true) { host?.copyAddress() } },
    )
}
