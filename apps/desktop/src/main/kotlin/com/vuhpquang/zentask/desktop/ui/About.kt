package com.vuhpquang.zentask.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowCircleDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.vuhpquang.zentask.desktop.Author
import com.vuhpquang.zentask.desktop.UpdateState
import com.vuhpquang.zentask.desktop.ZenTaskApp
import com.vuhpquang.zentask.tasks.MarkdownLite
import com.vuhpquang.zentask.tasks.MdBlock
import kotlinx.coroutines.CancellationException

/** A picture of the app's resources (`zentask.png`, `author.png`), sharp at any size. */
fun appPicture(name: String): BitmapPainter {
    val bytes = checkNotNull(ZenTaskApp::class.java.getResourceAsStream("/$name")) { "no $name in the app" }.use { it.readBytes() }
    return BitmapPainter(org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap(), filterQuality = FilterQuality.Medium)
}

/* ------------------------------------------------------------------ Updates */

/** Where an update stands, in the Mac's words. */
internal fun updateText(s: UpdateState): String = when (s) {
    UpdateState.Idle -> "Not checked yet"
    UpdateState.Checking -> "Checking for updates…"
    UpdateState.UpToDate -> "ZenTask is up to date"
    is UpdateState.Available -> "Version ${s.update.version} is available"
    is UpdateState.Downloading -> "Downloading…"
    is UpdateState.HandedToInstaller -> "The installer is open. ZenTask will close"
    is UpdateState.Installed -> "Version ${s.version} is installed. Restart ZenTask to use it"
    is UpdateState.Failed -> s.message
}

/** One line: a sign and where the update stands (app-shell's `UpdateStatusLabel`). */
@Composable
fun UpdateStatus(s: UpdateState, modifier: Modifier = Modifier) {
    val sign = when (s) {
        UpdateState.UpToDate, is UpdateState.Installed -> Icons.Filled.CheckCircle to Zen.colors.done
        is UpdateState.Available -> Icons.Filled.ArrowCircleDown to Zen.colors.accent
        is UpdateState.Failed -> Icons.Filled.Warning to Zen.colors.medium
        else -> null
    }
    Row(modifier, Arrangement.spacedBy(Zen.Space.s), Alignment.CenterVertically) {
        sign?.let { (icon, tint) -> Icon(icon, null, Modifier.size(Zen.About.sign), tint) }
        Text(updateText(s), color = if (sign == null) Zen.colors.secondary else Zen.colors.text, fontSize = 13.sp)
    }
}

/** The button that goes with it: check, install, or a spinner while it works. [small]: as in About, else as the other buttons of Settings. */
@Composable
fun UpdateAction(s: UpdateState, small: Boolean = false, onCheck: () -> Unit, onInstall: () -> Unit) {
    when (s) {
        is UpdateState.Available -> if (small) SmallButton("Install Update", primary = true, onClick = onInstall) else Button(onInstall, colors = accentButton()) { Text("Install Update") }
        UpdateState.Checking, is UpdateState.Downloading, is UpdateState.HandedToInstaller ->
            CircularProgressIndicator(Modifier.size(Zen.Space.l), color = Zen.colors.accent, strokeWidth = 2.dp)
        // Checking again would offer the version that is already there, waiting for the restart.
        is UpdateState.Installed -> Unit
        else -> if (small) SmallButton("Check for Updates", onClick = onCheck) else OutlinedButton(onCheck) { Text("Check for Updates") }
    }
}

/** A button of the Mac's size, for the pages that are the Mac's. */
@Composable
private fun SmallButton(text: String, primary: Boolean = false, onClick: () -> Unit) {
    val colors = if (primary) accentButton() else ButtonDefaults.buttonColors(containerColor = Zen.colors.card, contentColor = Zen.colors.text)
    Button(
        onClick, Modifier.height(Zen.About.button), colors = colors, shape = RoundedCornerShape(Zen.About.buttonRadius),
        border = if (primary) null else BorderStroke(Zen.Card.border, Zen.colors.line), contentPadding = PaddingValues(horizontal = Zen.Space.m),
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp) }
}

/** The Mac's setting of text: Material's own is wider and taller. */
@Composable
private fun MacText(content: @Composable () -> Unit) = ProvideTextStyle(TextStyle(letterSpacing = 0.sp, lineHeight = 1.3.em), content)

/* -------------------------------------------------------------------- About */

@Composable
fun AboutDialog(update: UpdateState, onCheck: () -> Unit, onInstall: () -> Unit, onWhatsNew: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Box(Modifier.width(Zen.About.width).clip(RoundedCornerShape(Zen.Card.radius)).background(Zen.colors.window)) {
            AboutCard(update, onCheck, onInstall, onWhatsNew, Modifier.verticalScroll(rememberScrollState()))
            Box(Modifier.align(Alignment.TopEnd).padding(Zen.Space.s)) { IconButton(Icons.Outlined.Close, "Close", onClick = onDismiss) }
        }
    }
}

/** What every app of the owner's says about itself, laid out as on the Mac (app-shell's `AboutView`, hub rule `app-shell.md`). */
@Composable
fun AboutCard(update: UpdateState, onCheck: () -> Unit, onInstall: () -> Unit, onWhatsNew: () -> Unit, modifier: Modifier = Modifier) = MacText {
    val uri = LocalUriHandler.current
    Column(modifier.fillMaxWidth().padding(Zen.Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(remember { appPicture("zentask.png") }, contentDescription = null, modifier = Modifier.size(Zen.About.icon))
        Spacer(Modifier.height(Zen.Space.m))
        Text("ZenTask", color = Zen.colors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(Zen.Space.xs))
        Text(ZenTaskApp.TAGLINE, color = Zen.colors.secondary, fontSize = 12.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Zen.Space.s))
        Text("Version ${ZenTaskApp.VERSION}", color = Zen.colors.secondary, fontSize = 12.sp)

        Spacer(Modifier.height(Zen.Space.l))
        Row(horizontalArrangement = Arrangement.spacedBy(Zen.Space.m), verticalAlignment = Alignment.CenterVertically) {
            UpdateStatus(update, Modifier.weight(1f, fill = false))
            UpdateAction(update, small = true, onCheck, onInstall)
        }
        Spacer(Modifier.height(Zen.Space.l))
        Row(horizontalArrangement = Arrangement.spacedBy(Zen.Space.s)) {
            SmallButton("What's New", onClick = onWhatsNew)
            SmallButton("Report Issue") { uri.openUri(ZenTaskApp.NEW_ISSUE) }
        }

        Box(Modifier.padding(vertical = Zen.Space.l).fillMaxWidth().height(1.dp).background(Zen.colors.line))

        Image(
            remember { appPicture("author.png") }, contentDescription = Author.NAME,
            modifier = Modifier.size(Zen.About.author).clip(CircleShape).pointerHoverIcon(PointerIcon.Hand).clickable { uri.openUri(Author.WEBSITE) },
        )
        Row(Modifier.padding(top = Zen.Space.xs), Arrangement.spacedBy(Zen.Space.xs), Alignment.CenterVertically) {
            Text("Made by", color = Zen.colors.secondary, fontSize = 12.sp)
            WebLink(Author.NAME, Author.WEBSITE, FontWeight.SemiBold)
        }
        Row(Modifier.padding(top = Zen.Space.xs), Arrangement.spacedBy(Zen.Space.s), Alignment.CenterVertically) {
            val links = listOf("vuhpquang.com" to Author.WEBSITE, "GitHub" to Author.GITHUB, "LinkedIn" to Author.LINKEDIN, "Source code" to ZenTaskApp.SOURCE)
            links.forEachIndexed { i, (name, url) ->
                if (i > 0) Text("·", color = Zen.colors.secondary, fontSize = 12.sp)
                WebLink(name, url)
            }
        }
        Text(Author.copyright(ZenTaskApp.FIRST_YEAR), color = Zen.colors.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = Zen.Space.s))
    }
}

@Composable
private fun WebLink(text: String, url: String, weight: FontWeight = FontWeight.Normal) {
    val uri = LocalUriHandler.current
    Text(
        text, color = Zen.colors.accentInk, fontSize = 12.sp, fontWeight = weight, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).pointerHoverIcon(PointerIcon.Hand).clickable { uri.openUri(url) },
    )
}

/* --------------------------------------------------------------- What's New */

/** The notes of the running version, from its GitHub release (app-shell's `WhatsNewView`). */
@Composable
fun WhatsNewDialog(load: suspend () -> String, onDismiss: () -> Unit) {
    var notes by remember { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(Unit) {
        notes = try {
            Result.success(load())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        WhatsNewCard(notes, onDismiss, Modifier.clip(RoundedCornerShape(Zen.Card.radius)))
    }
}

/** [notes]: null while they are on their way. */
@Composable
fun WhatsNewCard(notes: Result<String>?, onDismiss: () -> Unit, modifier: Modifier = Modifier) = MacText {
    val uri = LocalUriHandler.current
    Column(modifier.size(Zen.About.notesWidth, Zen.About.notesHeight).background(Zen.colors.window).padding(Zen.Space.xl)) {
        Text("What's New in ZenTask ${ZenTaskApp.VERSION}", color = Zen.colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Column(Modifier.padding(vertical = Zen.Space.m).weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(Zen.Space.s)) {
            val text = notes?.getOrNull()
            when {
                notes == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).size(Zen.Space.xl), color = Zen.colors.accent, strokeWidth = 2.dp)
                text == null -> Text("Couldn't load the release notes. Check your connection, or read them on GitHub.", color = Zen.colors.secondary, fontSize = 13.sp)
                text.isBlank() -> Text("This version has no release notes.", color = Zen.colors.secondary, fontSize = 13.sp)
                else -> MarkdownLite.blocks(text).forEach { NotesBlock(it) }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            SmallButton("View on GitHub") { uri.openUri(ZenTaskApp.RELEASE) }
            SmallButton("Done", primary = true, onClick = onDismiss)
        }
    }
}

@Composable
private fun NotesBlock(block: MdBlock) {
    val text = MarkdownLite.plain(block.text)
    when (block.kind) {
        MdBlock.BLANK, MdBlock.RULE -> Unit
        MdBlock.HEADING -> Text(text, color = Zen.colors.text, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = Zen.Space.xs))
        MdBlock.BULLET -> Row(horizontalArrangement = Arrangement.spacedBy(Zen.Space.s)) {
            Text("•", color = Zen.colors.secondary, fontSize = 13.sp)
            Text(text, color = Zen.colors.text, fontSize = 13.sp)
        }
        else -> Text(text, color = Zen.colors.text, fontSize = 13.sp)
    }
}
