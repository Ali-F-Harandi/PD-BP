@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package render

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.ui.AppBackdrop
import com.pokedaisy.app.companion.ui.AppMessage
import com.pokedaisy.app.companion.ui.MessageTone

/** The app's toast ([AppMessage]): over a game, top right (the ZOOM step, a DS LAYOUT's name), and at the bottom of the
 * library, as AppToast draws it. `-Pview=MODERN`, `-Pdark=true` and `-Ptheme=` show it in the other looks. */
fun appMessageShots(w: Int, h: Int, d: Float): List<Shot> = listOf(
    Shot("app-message-game", w, h, d, {
        val c: @Composable () -> Unit = {
            PreviewGame { Box(Modifier.fillMaxSize()) { AppMessage("Fast forward 3x", Modifier.align(Alignment.TopEnd).padding(12.dp), overGame = true) } }
        }
        c
    }),
    Shot("app-message-screen", w, h, d, {
        val c: @Composable () -> Unit = {
            Box(Modifier.fillMaxSize()) {
                AppBackdrop()
                AppMessage("Library refreshed: 42 games, 2 new, 1 not supported",
                    Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = 48.dp))
            }
        }
        c
    }),
    // SHINY ALERT's gold and UNCAUGHT ALERT's green over a game, beside a plain line: told apart at a glance in any theme.
    Shot("app-message-alerts", w, h, d, {
        val c: @Composable () -> Unit = {
            PreviewGame {
                androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().padding(12.dp),
                    horizontalAlignment = Alignment.End, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    AppMessage("SHINY EMBERPUP! After 312 wild battles", overGame = true, tone = MessageTone.SHINY)
                    AppMessage("Not caught yet: EMBERPUP!", overGame = true, tone = MessageTone.UNCAUGHT)
                    AppMessage("Zoom 2x", overGame = true)
                }
            }
        }
        c
    }),
)
