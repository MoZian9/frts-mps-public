package com.frts.mps.client.ui

import android.app.DatePickerDialog
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.client.AppState
import com.frts.mps.client.Media
import com.frts.mps.core.data.Names
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.i18n.RIGHTS_ROLES
import com.frts.mps.core.i18n.creditNameOf
import com.frts.mps.core.i18n.creditRoleOf
import com.frts.mps.core.i18n.rightsRoleLabel
import com.frts.mps.core.ui.MessageText
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.Chip
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.PickerField
import com.frts.mps.core.ui.PickerDialog
import com.frts.mps.core.ui.PriceDisplay
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.TopBar
import com.frts.mps.core.ui.money
import com.frts.mps.core.i18n.Languages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

class WriterRow(role: String = "music_lyrics") {
    var role by mutableStateOf(role)
    var name by mutableStateOf("")
}

/** The id inside a Spotify artist link, or null when it is not one. */
private val spotifyArtistRe = Regex(
    "^https?://open\\.spotify\\.com/(?:intl-[a-z-]+/)?artist/([A-Za-z0-9]{10,40})",
    RegexOption.IGNORE_CASE
)

private fun spotifyArtistId(link: String): String? =
    spotifyArtistRe.find(link.trim())?.groupValues?.get(1)

class TrackDraft(val key: String = UUID.randomUUID().toString()) {
    var open by mutableStateOf(true)
    var audioUri by mutableStateOf<Uri?>(null)
    var audioName by mutableStateOf("")
    var audioSize by mutableStateOf(0L)
    var coverUri by mutableStateOf<Uri?>(null)
    var trackName by mutableStateOf("")
    var artistName by mutableStateOf("")
    var explicit by mutableStateOf(false)
    var genre by mutableStateOf("")
    var hasProfile by mutableStateOf<Boolean?>(null)
    var spotify by mutableStateOf("")
    var apple by mutableStateOf("")
    val platforms = mutableStateListOf<String>()
    var speed by mutableStateOf("speed_asap")
    var dueDate by mutableStateOf("")
    var language by mutableStateOf("Arabic")
    var secondaryGenre by mutableStateOf("")
    var instrumental by mutableStateOf(false)
    var versionType by mutableStateOf("standard")
    var versionNote by mutableStateOf("")
    var durationMs by mutableStateOf(0L)
    var featuredArtist by mutableStateOf("")
    // The featured artist answers exactly the same profile questions as the
    // main artist: no reduced version for them.
    var featuredHasProfile by mutableStateOf<Boolean?>(null)
    var featuredSpotify by mutableStateOf("")
    var featuredApple by mutableStateOf("")
    var songwriter by mutableStateOf("original")
    var songwriterRole by mutableStateOf("composer")
    var songwriterName by mutableStateOf("")
    // True while this artist name came from another track, so a later edit in
    // that track can still fill it, and any edit here makes it his own.
    var artistAuto by mutableStateOf(false)
    // Rights holders: the role and the name, as many as the track has.
    val writers = mutableStateListOf<WriterRow>()
    // The name Spotify itself shows for the link he pasted.
    var artistLinkName by mutableStateOf("")
    var artistLinkErr by mutableStateOf("")
    // Set once he presses send, so every empty field says so at the same time.
    var attempted by mutableStateOf(false)
}

/** The settled ladder, in his order. ASAP is first. */
private val SPEEDS = listOf("speed_asap", "speed_3d", "speed_4d", "speed_5d", "speed_pick")

private fun speedLabel(key: String, arabic: Boolean): String = when (key) {
    "speed_asap" -> Str.speedAsap.of(arabic)
    "speed_3d" -> Str.speed3d.of(arabic)
    "speed_4d" -> Str.speed4d.of(arabic)
    "speed_5d" -> Str.speed5d.of(arabic)
    else -> Str.speedPick.of(arabic)
}

/** A picked date is priced by how far it is: 3 days, 4 days, 5 or more. */
private fun fileInfo(ctx: Context, uri: Uri): Pair<String, Long> {
    var name = ""
    var size = 0L
    runCatching {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val si = c.getColumnIndex(OpenableColumns.SIZE)
            if (c.moveToFirst()) {
                if (ni >= 0) name = c.getString(ni).orEmpty()
                if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
            }
        }
    }
    if (name.isBlank()) name = uri.lastPathSegment.orEmpty()
    return name to size
}

@Composable
fun UploadScreen(state: AppState, arabic: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    // Every draft starts with every platform ticked; he unticks what he does not want.
    val tracks = remember {
        mutableStateListOf(TrackDraft().also { d -> d.platforms.addAll(state.platforms()) })
    }
    var stage by remember { mutableStateOf(0) }
    var album by remember { mutableStateOf(true) }
    var albumDate by remember { mutableStateOf("") }

    // The custom date is the only option that needs a calendar, and it opens the
    // moment he picks it. Day six is the first day it offers; the shorter tiers
    // are their own options, and the server refuses anything earlier.
    fun showAlbumDate() {
        val min = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, 6)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        DatePickerDialog(
            ctx,
            { _, y, m, d ->
                val c = Calendar.getInstance().apply { set(y, m, d) }
                albumDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
            },
            min.get(Calendar.YEAR), min.get(Calendar.MONTH), min.get(Calendar.DAY_OF_MONTH)
        ).apply { datePicker.minDate = min.timeInMillis }.show()
    }
    var albumSpeed by remember { mutableStateOf("speed_asap") }
    var albumName by remember { mutableStateOf("") }
    var albumCover by remember { mutableStateOf<Uri?>(null) }
    var albumCoverName by remember { mutableStateOf("") }
    var albumVersion by remember { mutableStateOf("standard") }
    var albumVersionNote by remember { mutableStateOf("") }
    var shot by remember { mutableStateOf<Uri?>(null) }
    var shotName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(false) }
    // The two declarations the studio needs before anything goes to the stores.
    var attestRights by remember { mutableStateOf(false) }
    var attestArt by remember { mutableStateOf(false) }

    val prices = state.config.optJSONObject("prices") ?: JSONObject()
    fun priceOf(speed: String): Int = prices.optInt(speed, 0)

    fun newDraft(): TrackDraft = TrackDraft().also { d -> d.platforms.addAll(state.platforms()) }

    fun isAlbumNow(): Boolean = tracks.size > 1 && album

    /** Whole days from today to a yyyy-MM-dd date, both at midnight. */
    fun daysUntil(date: String): Int? {
        if (date.isBlank()) return null
        val parsed = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date) }.getOrNull()
            ?: return null
        fun midnight(ms: Long): Long = Calendar.getInstance().apply {
            timeInMillis = ms
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return ((midnight(parsed.time) - midnight(System.currentTimeMillis())) / 86400000L).toInt()
    }

    /**
     * The price of a tier. A picked date is a flat 50 from the earliest allowed
     * date onward, the same as the last rung of the ladder; distance no longer
     * changes it.
     */
    fun priceFor(speed: String, due: String): Int =
        if (speed == "speed_pick") priceOf("speed_pick") else priceOf(speed)

    /** An album carries one speed for every track in it. */
    fun speedOf(t: TrackDraft): String = if (isAlbumNow()) albumSpeed else t.speed

    fun dueOf(t: TrackDraft): String =
        if (speedOf(t) == "speed_pick") (if (isAlbumNow()) albumDate else t.dueDate) else ""

    fun lineTotal(t: TrackDraft): Int = priceFor(speedOf(t), dueOf(t))

    /**
     * The settled rule: 35% on the cheapest track once when a track in the order
     * is on the within-a-day tier, 25% when every track is, and nothing under two
     * tracks. An album is measured by its own single tier.
     */
    /** Settled: 35% when every track is on the 6-to-48-hour option, else 25%. */
    fun pctNow(): Int {
        if (tracks.size < 2) return 0
        // 35% only when every track is on the 6-to-48-hour option; otherwise 25%.
        // Either way the amount lands on exactly one track, the cheapest.
        return if (tracks.all { speedOf(it) == "speed_asap" }) 35 else 25
    }

    fun discountNow(): Int {
        val list = tracks.map { lineTotal(it) }
        if (list.isEmpty()) return 0
        val cheap = list.minOrNull() ?: 0
        return cheap * pctNow() / 100
    }

    fun totalNow(): Int {
        val list = tracks.map { lineTotal(it) }
        if (list.isEmpty()) return 0
        return list.sum() - discountNow()
    }

    fun submit() {
        error = null
        for (t in tracks) t.attempted = true
        for ((i, t) in tracks.withIndex()) {
            if (t.audioUri == null) { error = "${Str.trackFile.of(arabic)} ${i + 1}: ${Str.required.of(arabic)}"; return }
            if (t.coverUri == null) { error = "${Str.cover.of(arabic)} ${i + 1}: ${Str.required.of(arabic)}"; return }
            val titleIssue = Names.title(t.trackName)
            if (titleIssue != null) {
                error = "${Str.trackName.of(arabic)} ${i + 1}: ${Names.message(titleIssue, arabic)}"
                return
            }
            val artistIssue = Names.artist(t.artistName)
            if (artistIssue != null) {
                error = "${Str.artistName.of(arabic)} ${i + 1}: ${Names.message(artistIssue, arabic)}"
                return
            }
            if (t.platforms.isEmpty()) { error = Str.pickPlatform.of(arabic); return }
            if (t.hasProfile == true && t.spotify.isBlank()) { error = Str.spotifyRequired.of(arabic); return }
            if (!isAlbumNow() && t.speed == "speed_pick" && t.dueDate.isBlank()) {
                error = "${Str.pickDate.of(arabic)} ${Str.required.of(arabic)}"
                return
            }
            // Jumpstr will not take a release without a genre, and a rights role
            // with no name is not a rights holder. It stops here, not there.
            if (t.genre.isBlank()) { error = "${Str.genre.of(arabic)} ${i + 1}: ${Str.required.of(arabic)}"; return }
            if (t.writers.isEmpty()) { error = "${Str.rightsTitle.of(arabic)} ${i + 1}: ${Str.rightsAdd.of(arabic)}"; return }
            if (t.writers.any { it.name.isBlank() }) { error = "${Str.rightsName.of(arabic)} ${i + 1}: ${Str.required.of(arabic)}"; return }
        }
        if (isAlbumNow() && albumName.isBlank()) { error = Str.albumNameRequired.of(arabic); return }
        if (isAlbumNow() && albumCover == null) { error = Str.albumCoverRequired.of(arabic); return }
        if (isAlbumNow() && albumSpeed == "speed_pick" && albumDate.isBlank()) {
            error = Str.albumDateRequired.of(arabic)
            return
        }

        busy = true
        scope.launch {
            try {
                val deviceId = state.deviceKey
                val items = JSONArray()
                var done = 0
                val steps = tracks.size * 2 + 1
                for (t in tracks) {
                    // audio
                    val (name, size) = withContext(Dispatchers.IO) { fileInfo(ctx, t.audioUri!!) }
                    if (size > 200L * 1024 * 1024) throw IllegalStateException(Str.audioTooBig.of(arabic))
                    if (t.durationMs in 1..29_999) throw IllegalStateException(Str.audioTooShort.of(arabic))
                    if (t.durationMs > 15 * 60_000L) throw IllegalStateException(Str.audioTooLong.of(arabic))
                    val ext = name.substringAfterLast('.', "").lowercase()
                    val allowed = listOf("wav", "mp3", "m4a", "flac", "aiff", "wma")
                    var file = withContext(Dispatchers.IO) {
                        val tmp = File(ctx.cacheDir, "up-${t.key}.${if (ext in allowed) ext else "wav"}")
                        ctx.contentResolver.openInputStream(t.audioUri!!)!!.use { input ->
                            tmp.outputStream().use { input.copyTo(it) }
                        }
                        tmp
                    }
                    var sendName = name
                    if (ext !in allowed) {
                        val wav = withContext(Dispatchers.IO) {
                            Media.toWav44100_24(ctx, t.audioUri!!, File(ctx.cacheDir, "conv-${t.key}.wav"))
                        } ?: throw IllegalStateException(Str.audioBadFormat.of(arabic))
                        file = wav
                        sendName = "track.wav"
                    }
                    if (file.length() > 200L * 1024 * 1024) throw IllegalStateException(Str.audioTooBig.of(arabic))
                    val contentType = when (sendName.substringAfterLast('.', "").lowercase()) {
                        "wav" -> "audio/wav"
                        "mp3" -> "audio/mpeg"
                        "m4a" -> "audio/mp4"
                        "flac" -> "audio/flac"
                        "aiff" -> "audio/aiff"
                        "wma" -> "audio/x-ms-wma"
                        else -> "application/octet-stream"
                    }
                    val audioBase = "audio/$deviceId/${t.key}"
                    val parts = withContext(Dispatchers.IO) {
                        Media.uploadParts(state.api, "frts-audio", audioBase, file, contentType, deviceId) { d, total ->
                            val within = if (total > 0) d.toFloat() / total else 0f
                            progress = ((done + within) / steps).coerceIn(0f, 1f)
                        }
                    }
                    done++
                    // cover
                    val coverFile = withContext(Dispatchers.IO) {
                        Media.fitSquare(ctx, t.coverUri!!, File(ctx.cacheDir, "cover-${t.key}.png"))
                    }
                    withContext(Dispatchers.IO) {
                        state.api.uploadFile("frts-covers", "covers/$deviceId/${t.key}.png", coverFile, "image/png", deviceKey = deviceId)
                    }
                    done++
                    progress = (done.toFloat() / steps).coerceIn(0f, 1f)

                    items.put(
                        JSONObject()
                            .put("track_name", t.trackName)
                            .put("artist_name", t.artistName)
                            .put("explicit", t.explicit)
                            .put("genre", t.genre)
                            .put("platforms", JSONArray(t.platforms.toList()))
                            .put("has_profile", t.hasProfile == true || t.spotify.isNotBlank())
                            .put("spotify_url", t.spotify)
                            .put("apple_url", t.apple)
                            .put("speed", speedOf(t))
                            .put("due_date", t.dueDate)
                            .put("language", t.language)
                            .put("secondary_genre", t.secondaryGenre)
                            .put("instrumental", t.instrumental)
                            .put("version_type", t.versionType)
                            .put("version_note", t.versionNote)
                            .put("featured_artist", t.featuredArtist)
                            .put("featured_has_profile", t.featuredHasProfile ?: false)
                            .put("featured_spotify_url", t.featuredSpotify)
                            .put("featured_apple_url", t.featuredApple)
                            .put("songwriter", t.songwriter)
                            .put("songwriter_role", creditRoleOf(t.writers.map { it.role to it.name }))
                            .put("songwriter_name", creditNameOf(t.writers.map { it.role to it.name }))
                            .put("writers", JSONArray().also { arr ->
                                for (w in t.writers) {
                                    if (w.name.isBlank()) continue
                                    arr.put(JSONObject().put("role", w.role).put("name", w.name.trim()))
                                }
                            })
                            .put("audio_path", "frts-audio/$audioBase")
                            .put("audio_parts", parts)
                            .put("audio_bytes", file.length())
                            .put("cover_path", "frts-covers/covers/$deviceId/${t.key}.png")
                    )
                }
                // the album's own artwork, separate from each track's cover
                var albumCoverPath: String? = null
                if (isAlbumNow() && albumCover != null) {
                    val file = withContext(Dispatchers.IO) {
                        Media.fitSquare(ctx, albumCover!!, File(ctx.cacheDir, "album-cover.png"))
                    }
                    val objectName = "album/$deviceId/${UUID.randomUUID()}.png"
                    withContext(Dispatchers.IO) {
                        state.api.uploadFile("frts-covers", objectName, file, "image/png", deviceKey = deviceId)
                    }
                    albumCoverPath = "frts-covers/$objectName"
                }
                // No transfer screenshot: payment is asked for by a notice, never here.
                progress = 1f
                withContext(Dispatchers.IO) {
                    state.createOrder(
                        "track", items, null,
                        isAlbum = isAlbumNow(),
                        albumDate = if (isAlbumNow() && albumSpeed == "speed_pick") albumDate else null,
                        albumSpeed = if (isAlbumNow()) albumSpeed else null,
                        albumName = if (isAlbumNow()) albumName else null,
                        albumCover = albumCoverPath,
                        albumVersion = if (isAlbumNow()) albumVersion else null,
                        albumVersionNote = if (isAlbumNow()) albumVersionNote else null,
                        attested = attestRights && attestArt
                    )
                }
                sent = true
            } catch (e: Throwable) {
                error = if (e is IllegalStateException) e.message else state.messageOf(e)
            } finally {
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.newTrackOrder.of(arabic), onBack = onBack)

        if (stage < 2) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (stage == 0) {
                    CardBox {
                        Label(Str.askCount.of(arabic))
                        Text(Str.askCountHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                        Spacer(Modifier.height(12.dp))
                        ChoiceRow(Str.oneTrack.of(arabic), Str.oneTrackDesc.of(arabic)) {
                            album = false
                            tracks.clear()
                            tracks.add(newDraft())
                            stage = 2
                        }
                        Spacer(Modifier.height(10.dp))
                        ChoiceRow(Str.manyTracks.of(arabic), Str.manyTracksDesc.of(arabic)) {
                            stage = 1
                        }
                    }
                } else {
                    CardBox {
                        Label(Str.askKind.of(arabic))
                        Text(Str.askKindHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                        Spacer(Modifier.height(12.dp))
                        ChoiceRow(Str.albumOne.of(arabic), Str.albumHint.of(arabic)) {
                            album = true
                            tracks.clear()
                            tracks.add(newDraft())
                            tracks.add(newDraft())
                            stage = 2
                        }
                        Spacer(Modifier.height(10.dp))
                        ChoiceRow(Str.albumSeparate.of(arabic), Str.separateDateHint.of(arabic)) {
                            album = false
                            tracks.clear()
                            tracks.add(newDraft())
                            tracks.add(newDraft())
                            stage = 2
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(Str.back.of(arabic)) { stage = 0 }
                }
            }
            return@Column
        }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            tracks.forEachIndexed { index, t ->
                TrackCard(
                    state, arabic, t, index + 1,
                    priceOf = { speed -> priceOf(speed) },
                    priceFor = { speed, due -> priceFor(speed, due) },
                    hideDate = isAlbumNow(),
                    onArtist = { v ->
                        // In an album, one artist typed in any track fills the
                        // others that hold nothing of their own. Each track stays
                        // editable afterwards, and its own edit stops the fill.
                        t.artistAuto = false
                        if (album) {
                            for (other in tracks) {
                                if (other !== t && (other.artistName.isBlank() || other.artistAuto)) {
                                    other.artistName = v
                                    other.artistAuto = true
                                }
                            }
                        }
                    },
                    onRemove = { if (tracks.size > 1) tracks.remove(t) }
                )
                Spacer(Modifier.height(12.dp))
            }

            SecondaryButton(Str.addTrack.of(arabic)) { tracks.add(newDraft()) }

            if (tracks.size > 1) {
                Spacer(Modifier.height(12.dp))
                SecondaryButton(Str.copyCredits.of(arabic)) {
                    val first = tracks.firstOrNull()
                    if (first != null) {
                        for (other in tracks) {
                            if (other !== first) {
                                other.songwriterRole = first.songwriterRole
                                other.songwriterName = first.songwriterName
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                CardBox {
                    Label(if (album) Str.albumOne.of(arabic) else Str.albumSeparate.of(arabic))
                    Spacer(Modifier.height(10.dp))
                    if (album) {
                        Field(Str.albumName.of(arabic), albumName, { albumName = it })
                        Label(Str.albumCoverLabel.of(arabic))
                        val pickAlbumCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
                            if (u != null) {
                                albumCover = u
                                albumCoverName = fileInfo(ctx, u).first
                            }
                        }
                        SecondaryButton(albumCoverName.ifBlank { Str.chooseImage.of(arabic) }) {
                            pickAlbumCover.launch("image/*")
                        }
                        Spacer(Modifier.height(10.dp))
                        Label(Str.versionQ.of(arabic))
                        Row(Modifier.padding(top = 8.dp)) {
                            Chip(Str.versionStandard.of(arabic), albumVersion == "standard") { albumVersion = "standard" }
                            Chip(Str.versionRadio.of(arabic), albumVersion == "radio") { albumVersion = "radio" }
                            Chip(Str.versionOther.of(arabic), albumVersion == "other") { albumVersion = "other" }
                        }
                        if (albumVersion == "other") {
                            Field(Str.versionNote.of(arabic), albumVersionNote, { albumVersionNote = it })
                        }
                    }
                    Label(Str.albumSpeed.of(arabic))
                    Column(Modifier.padding(top = 8.dp)) {
                        for (key in SPEEDS) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { albumSpeed = key; if (key == "speed_pick" && albumDate.isBlank()) showAlbumDate() }
                                    .background(
                                        if (albumSpeed == key) Palette.Green.copy(alpha = 0.10f)
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(speedLabel(key, arabic))
                                    if (key == "speed_asap") {
                                        Text(
                                            Str.speedAsapNote.of(arabic),
                                            fontSize = 11.sp, color = Palette.InkSoft
                                        )
                                    }
                                }
                                val ladder = if (key == "speed_pick") Str.speedByDate.of(arabic)
                                             else money(priceOf(key), arabic)
                                if (ladder.isNotBlank()) {
                                    Text(ladder, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                    if (albumSpeed == "speed_pick") {
                        SecondaryButton(
                            if (albumDate.isBlank()) Str.pickDate.of(arabic) else albumDate
                        ) { showAlbumDate() }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            CardBox {
                Text(Str.payByNotice.of(arabic), fontSize = 13.sp, color = Palette.InkSoft)
            }

            Spacer(Modifier.height(18.dp))
            CardBox {
                Row(Modifier.fillMaxWidth()) {
                    Text(Str.discount.of(arabic), modifier = Modifier.weight(1f))
                    if (!PriceDisplay.hidden) {
                        Text("-" + money(discountNow(), arabic), color = Palette.GreenDeep, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(Str.total.of(arabic), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (!PriceDisplay.hidden) {
                        Text(money(totalNow(), arabic), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (busy) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text(Str.uploading.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
            }
            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(error!!, color = Palette.Red)
            }

            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.attestTitle.of(arabic))
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = attestRights, onCheckedChange = { attestRights = it })
                    Text(Str.attestRights.of(arabic), fontSize = 13.sp)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = attestArt, onCheckedChange = { attestArt = it })
                    Text(Str.attestArt.of(arabic), fontSize = 13.sp)
                }
                if (!(attestRights && attestArt)) {
                    Text(Str.attestNeeded.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                }
            }

            Spacer(Modifier.height(18.dp))
            PrimaryButton(
                Str.sendOrder.of(arabic),
                enabled = attestRights && attestArt,
                busy = busy,
                onClick = { submit() }
            )
            Spacer(Modifier.height(28.dp))
        }
    }

    if (sent) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text(Str.ok.of(arabic), fontWeight = FontWeight.Bold) },
            text = { Text(Str.received.of(arabic)) },
            confirmButton = {
                TextButton(onClick = { onBack() }) { Text(Str.ok.of(arabic)) }
            }
        )
    }
}

@Composable
private fun TrackCard(
    state: AppState,
    arabic: Boolean,
    t: TrackDraft,
    number: Int,
    priceOf: (String) -> Int,
    priceFor: (String, String) -> Int,
    hideDate: Boolean,
    onArtist: (String) -> Unit,
    onRemove: () -> Unit
) {
    val ctx = LocalContext.current
    var picker by remember { mutableStateOf<String?>(null) }

    // Same rule on a single track: the custom date opens its calendar at once,
    // and day six is the earliest day it can offer.
    fun showTrackDate() {
        val min = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, 6)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        DatePickerDialog(
            ctx,
            { _, y, m, d ->
                val c = Calendar.getInstance().apply { set(y, m, d) }
                t.dueDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
            },
            min.get(Calendar.YEAR), min.get(Calendar.MONTH), min.get(Calendar.DAY_OF_MONTH)
        ).apply { datePicker.minDate = min.timeInMillis }.show()
    }

    CardBox {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${Str.trackNo.of(arabic)} $number",
                    style = MaterialTheme.typography.titleMedium
                )
                if (!t.open && t.trackName.isNotBlank()) {
                    Text(t.trackName, fontSize = 13.sp, color = Palette.InkSoft)
                }
            }
            IconButton(onClick = { t.open = !t.open }) {
                Icon(
                    if (t.open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Palette.InkSoft
                )
            }
            IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, null, tint = Palette.InkSoft) }
        }

        // A closed block keeps everything it holds; it only hides the fields.
        if (!t.open) return@CardBox

        val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                val (name, size) = fileInfo(ctx, uri)
                t.audioUri = uri
                t.audioName = name
                t.audioSize = size
                // The site takes 30 seconds to 15 minutes; checked here so it is
                // caught before anything uploads.
                t.durationMs = runCatching {
                    val mmr = android.media.MediaMetadataRetriever()
                    mmr.setDataSource(ctx, uri)
                    val ms = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                    mmr.release()
                    ms
                }.getOrDefault(0L)
            }
        }
        // The two label lines are automatic, in Latin order, above every field.
        val year = Calendar.getInstance().get(Calendar.YEAR)
        MessageText(
            "\u00a9 $year FRTS Media Production \u00b7 \u2117 $year FRTS Media Production",
            fontSize = 12.sp, color = Palette.InkSoft
        )

        // The date is asked first when the ladder asks for one, as on the site.
        if (t.speed == "speed_pick" && !hideDate) {
            Spacer(Modifier.height(8.dp))
            SecondaryButton(if (t.dueDate.isBlank()) Str.pickDate.of(arabic) else t.dueDate) { showTrackDate() }
            if (t.attempted && t.dueDate.isBlank()) Note(Str.required.of(arabic))
        }

        Spacer(Modifier.height(12.dp))
        Label(Str.cover.of(arabic))
        Spacer(Modifier.height(8.dp))
        val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) t.coverUri = uri
        }
        SecondaryButton(if (t.coverUri == null) Str.chooseImage.of(arabic) else fileInfo(ctx, t.coverUri!!).first) {
            pickCover.launch("image/*")
        }
        if (t.coverUri != null) {
            TextButton(onClick = { t.coverUri = null }) {
                Text(Str.removeFile.of(arabic), color = Palette.Red)
            }
        }
        if (t.attempted && t.coverUri == null) Note(Str.required.of(arabic))

        Field(
            Str.artistName.of(arabic), t.artistName,
            { v -> t.artistName = v; onArtist(v) },
            error = if (t.artistName.isBlank()) null
            else Names.artist(t.artistName)?.let { Names.message(it, arabic) }
        )
        if (t.attempted && t.artistName.isBlank()) Note(Str.required.of(arabic))

        // The profile choice sits directly under the artist name, as on the site.
        Spacer(Modifier.height(10.dp))
        Label(Str.profileQ.of(arabic))
        Row(Modifier.padding(top = 8.dp)) {
            Chip(Str.haveProfile.of(arabic), t.hasProfile == true) { t.hasProfile = true }
            Chip(Str.needProfile.of(arabic), t.hasProfile == false) { t.hasProfile = false }
        }
        if (t.hasProfile == true) {
            Field(Str.artistLink.of(arabic), t.spotify, { t.spotify = it })
            // The link is the truth: the name comes from Spotify's own page.
            LaunchedEffect(t.spotify, t.hasProfile) {
                val link = t.spotify.trim()
                if (link.isEmpty()) {
                    t.artistLinkName = ""
                    t.artistLinkErr = ""
                    return@LaunchedEffect
                }
                val id = spotifyArtistId(link)
                if (id == null) {
                    t.artistLinkName = ""
                    t.artistLinkErr = Str.artistLinkBad.of(arabic)
                    return@LaunchedEffect
                }
                kotlinx.coroutines.delay(400)
                val found = withContext(Dispatchers.IO) {
                    runCatching { state.api.spotifyArtistName(id) }.getOrNull()
                }
                if (found.isNullOrBlank()) {
                    t.artistLinkName = ""
                    t.artistLinkErr = Str.artistLinkUnread.of(arabic)
                } else {
                    t.artistLinkName = found
                    t.artistLinkErr = ""
                }
            }
            if (t.artistLinkErr.isNotBlank()) Note(t.artistLinkErr)
            if (t.artistLinkName.isNotBlank()) {
                Text(t.artistLinkName, fontSize = 12.sp, color = Palette.GreenDeep)
            }
            if (t.attempted && t.spotify.isBlank()) Note(Str.required.of(arabic))
            Field(Str.appleLink.of(arabic), t.apple, { t.apple = it })
        }

        Spacer(Modifier.height(6.dp))
        PickerField(Str.genre.of(arabic), t.genre, Str.chooseGenre.of(arabic)) { picker = "genre" }
        if (t.attempted && t.genre.isBlank()) Note(Str.required.of(arabic))
        PickerField(Str.secondaryGenre.of(arabic), t.secondaryGenre, Str.none.of(arabic)) { picker = "genre2" }
        PickerField(Str.audioLanguage.of(arabic), t.language, Str.choose.of(arabic)) { picker = "language" }

        Field(
            Str.trackName.of(arabic), t.trackName, { t.trackName = it },
            error = if (t.trackName.isBlank()) null
            else Names.title(t.trackName)?.let { Names.message(it, arabic) }
        )
        if (t.attempted && t.trackName.isBlank()) Note(Str.required.of(arabic))

        Spacer(Modifier.height(10.dp))
        Label(Str.versionQ.of(arabic))
        Row(Modifier.padding(top = 8.dp)) {
            Chip(Str.versionStandard.of(arabic), t.versionType == "standard") { t.versionType = "standard" }
            Chip(Str.versionRadio.of(arabic), t.versionType == "radio") { t.versionType = "radio" }
            Chip(Str.versionOther.of(arabic), t.versionType == "other") { t.versionType = "other" }
        }
        if (t.versionType == "other") {
            Field(Str.versionNote.of(arabic), t.versionNote, { t.versionNote = it })
        }

        Field(Str.featuredArtist.of(arabic), t.featuredArtist, { t.featuredArtist = it })
        if (t.featuredArtist.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Label(Str.featuredProfileQ.of(arabic))
            Row(Modifier.padding(top = 8.dp)) {
                Chip(Str.haveProfile.of(arabic), t.featuredHasProfile == true) { t.featuredHasProfile = true }
                Chip(Str.needProfile.of(arabic), t.featuredHasProfile == false) { t.featuredHasProfile = false }
            }
            if (t.featuredHasProfile == true) {
                Field(Str.spotifyLink.of(arabic), t.featuredSpotify, { t.featuredSpotify = it })
                if (t.attempted && t.featuredSpotify.isBlank()) Note(Str.required.of(arabic))
                Field(Str.appleLink.of(arabic), t.featuredApple, { t.featuredApple = it })
            }
        }

        Spacer(Modifier.height(10.dp))
        Label(Str.instrumentalQ.of(arabic))
        Row(Modifier.padding(top = 8.dp)) {
            Chip(Str.withLyrics.of(arabic), !t.instrumental) { t.instrumental = false }
            Chip(Str.instrumentalOnly.of(arabic), t.instrumental) { t.instrumental = true }
        }

        Spacer(Modifier.height(6.dp))
        Label(Str.songwriterQ.of(arabic))
        Row(Modifier.padding(top = 8.dp)) {
            Chip(Str.songwriterOriginal.of(arabic), t.songwriter == "original") { t.songwriter = "original" }
            Chip(Str.songwriterCover.of(arabic), t.songwriter == "cover") { t.songwriter = "cover" }
        }

        // Rights holders: the role, the name, and as many as he needs.
        Spacer(Modifier.height(12.dp))
        Label(Str.rightsTitle.of(arabic))
        t.writers.forEachIndexed { wi, w ->
            Spacer(Modifier.height(8.dp))
            CardBox {
                Text(Str.rightsRole.of(arabic), fontSize = 13.sp, color = Palette.InkSoft)
                Row(Modifier.padding(top = 6.dp)) {
                    Chip(rightsRoleLabel(RIGHTS_ROLES[0], arabic), w.role == RIGHTS_ROLES[0]) { w.role = RIGHTS_ROLES[0] }
                    Chip(rightsRoleLabel(RIGHTS_ROLES[1], arabic), w.role == RIGHTS_ROLES[1]) { w.role = RIGHTS_ROLES[1] }
                }
                Row(Modifier.padding(top = 6.dp)) {
                    Chip(rightsRoleLabel(RIGHTS_ROLES[2], arabic), w.role == RIGHTS_ROLES[2]) { w.role = RIGHTS_ROLES[2] }
                    Chip(rightsRoleLabel(RIGHTS_ROLES[3], arabic), w.role == RIGHTS_ROLES[3]) { w.role = RIGHTS_ROLES[3] }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Field(Str.rightsName.of(arabic), w.name, { w.name = it })
                    }
                    IconButton(onClick = { t.writers.remove(w) }) {
                        Icon(Icons.Filled.Close, null, tint = Palette.InkSoft)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        SecondaryButton(Str.rightsAdd.of(arabic)) { t.writers.add(WriterRow()) }
        if (t.attempted && (t.writers.isEmpty() || t.writers.any { it.name.isBlank() })) {
            Note(Str.required.of(arabic))
        }

        Spacer(Modifier.height(12.dp))
        Label(Str.trackFile.of(arabic))
        Spacer(Modifier.height(8.dp))
        SecondaryButton(
            if (t.audioName.isBlank()) Str.chooseFile.of(arabic)
            else t.audioName + "  (" + (t.audioSize / (1024 * 1024)) + " MB)"
        ) { pickAudio.launch("audio/*") }
        if (t.audioUri != null) {
            TextButton(onClick = {
                t.audioUri = null; t.audioName = ""; t.audioSize = 0L; t.durationMs = 0L
            }) { Text(Str.removeFile.of(arabic), color = Palette.Red) }
        }
        if (t.attempted && t.audioUri == null) Note(Str.required.of(arabic))

        Spacer(Modifier.height(10.dp))
        Label(Str.explicitQ.of(arabic))
        Row(Modifier.padding(top = 8.dp)) {
            Chip(Str.explicitNo.of(arabic), !t.explicit) { t.explicit = false }
            Chip(Str.explicitYes.of(arabic), t.explicit) { t.explicit = true }
        }

        Spacer(Modifier.height(12.dp))
        Label(Str.platforms.of(arabic))
        Column(Modifier.padding(top = 8.dp)) {
            for (p in state.platforms()) {
                val on = t.platforms.contains(p)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { if (on) t.platforms.remove(p) else t.platforms.add(p) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(p, modifier = Modifier.weight(1f))
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (on) Palette.Green else Color.Transparent)
                            .border(1.5.dp, if (on) Palette.Green else Palette.InkSoft.copy(alpha = 0.45f),
                                RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (on) {
                            Icon(
                                Icons.Filled.Check, null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
        if (t.attempted && t.platforms.isEmpty()) Note(Str.pickPlatform.of(arabic))

        Spacer(Modifier.height(10.dp))
        Label(Str.speed.of(arabic))
        Column(Modifier.padding(top = 8.dp)) {
            for (key in SPEEDS) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { t.speed = key; if (key == "speed_pick" && t.dueDate.isBlank()) showTrackDate() }
                        .background(if (t.speed == key) Palette.Green.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(speedLabel(key, arabic))
                        if (key == "speed_asap") {
                            Text(Str.speedAsapNote.of(arabic), fontSize = 11.sp, color = Palette.InkSoft)
                        }
                    }
                    val ladder = if (key == "speed_pick") Str.speedByDate.of(arabic)
                                 else money(priceOf(key), arabic)
                    if (ladder.isNotBlank()) {
                        Text(ladder, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    when (picker) {
        "genre" -> PickerDialog(
            Str.genre.of(arabic), state.genres(), t.genre, arabic, false,
            { t.genre = it ?: "" }, { picker = null }
        )
        "genre2" -> PickerDialog(
            Str.secondaryGenre.of(arabic), state.genres(), t.secondaryGenre, arabic, true,
            { t.secondaryGenre = it ?: "" }, { picker = null }
        )
        "language" -> PickerDialog(
            Str.audioLanguage.of(arabic), Languages.all, t.language, arabic, false,
            { t.language = it ?: "Arabic" }, { picker = null }
        )
    }
}

/** A field's own red line, under it, the way the site shows a missing field. */
@Composable
private fun Note(text: String) {
    Text(text, fontSize = 12.sp, color = Palette.Red, modifier = Modifier.padding(top = 4.dp))
}

/** One clear choice: what it is, what it means, and a chevron saying it opens. */
@Composable
private fun ChoiceRow(title: String, desc: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Palette.Green.copy(alpha = 0.07f))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(desc, fontSize = 12.sp, color = Palette.InkSoft)
        }
        Icon(Icons.Filled.ChevronRight, null, tint = Palette.Green)
    }
}
