package app.muse.app.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.muse.app.museApp
import app.muse.core.Project
import app.muse.core.USER
import app.muse.core.colorToArgb
import kotlinx.serialization.json.*

/** A 48dp arrow instead of a "← Back" text button, so titles keep their room at large font sizes. */
@Composable
fun BackButton(back: () -> Unit) = IconButton(onClick = back, modifier = Modifier.semantics { contentDescription = "Back" }) {
    Text("←", style = MaterialTheme.typography.titleLarge)
}

fun jsonArgs(vararg p: Pair<String, Any?>) = buildJsonObject {
    p.forEach { (k, v) ->
        when (v) {
            null -> {}
            is String -> put(k, v)
            is Number -> put(k, v)
            is Boolean -> put(k, v)
            is JsonElement -> put(k, v)
            else -> error("unsupported argument $k")
        }
    }
}

/** Runs a Muse tool as the user. Shows the error and returns null when it fails. */
fun Context.run(tool: String, vararg args: Pair<String, Any?>): JsonElement? {
    val r = museApp.muse.call(tool, jsonArgs(*args), USER)
    if (r["ok"]?.jsonPrimitive?.boolean == true) return r["result"]
    Toast.makeText(this, r["error"]?.jsonPrimitive?.content ?: "Failed", Toast.LENGTH_LONG).show()
    return null
}

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun JsonElement.str(k: String) = jsonObject[k]!!.jsonPrimitive.content

/** Re-reads a project whenever anything changes (user or agent). */
@Composable
inline fun <reified T : Project> rememberProject(id: String): T? {
    val app = LocalContext.current.museApp
    val tick by app.changes.collectAsState()
    return remember(tick, id) { app.muse.project(id) as? T }
}

/** Keys the caller can use to recompute derived state (undo availability, lists) after any change. */
@Composable
fun rememberTick(): Long = LocalContext.current.museApp.changes.collectAsState().value

val PALETTE = listOf(
    "#FF111111" to "Black", "#FFFFFFFF" to "White", "#FF9E9E9E" to "Grey", "#FFE53935" to "Red", "#FFFB8C00" to "Orange",
    "#FFFDD835" to "Yellow", "#FF43A047" to "Green", "#FF00ACC1" to "Cyan", "#FF1E88E5" to "Blue", "#FF8E24AA" to "Purple",
    "#FFF06292" to "Pink", "#FF6D4C41" to "Brown",
)

@Composable
fun ColorRow(selected: String?, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
        items(PALETTE) { (hex, name) ->
            val isSel = hex.equals(selected, ignoreCase = true)
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(colorToArgb(hex)))
                    .border(if (isSel) 3.dp else 1.dp, if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { onPick(hex) }
                    .semantics { contentDescription = name; this.selected = isSel }
            )
        }
    }
}
