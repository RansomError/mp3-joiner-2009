package com.retro.mp3joiner

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.PushbackInputStream
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private data class Track(val uri: Uri, val name: String)
    private val tracks = mutableListOf<Track>()
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var trackContainer: LinearLayout
    private lateinit var countLabel: TextView
    private lateinit var statusLabel: TextView
    private lateinit var nameInput: EditText
    private lateinit var folderButton: Button
    private lateinit var joinButton: Button
    private lateinit var shareButton: Button

    private var destinationTree: Uri? = null
    private var lastOutputUri: Uri? = null
    private var working = false

    companion object {
        private const val REQUEST_PICK_AUDIO = 101
        private const val REQUEST_PICK_FOLDER = 102
        private const val PREFS = "mp3_joiner_settings"
        private const val KEY_FOLDER = "destination_tree"
        private const val NAVY = 0xFF18354D.toInt()
        private const val BLUE = 0xFF28627C.toInt()
        private const val PALE = 0xFFF0F1E9.toInt()
        private const val INK = 0xFF1E2B31.toInt()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        destinationTree = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString(KEY_FOLDER, null)?.let(Uri::parse)
        buildInterface()
        refreshFolderLabel()
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun buildInterface() {
        val scroll = ScrollView(this).apply { setBackgroundColor(0xFFD8DCD7.toInt()) }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(20))
        }
        scroll.addView(page)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(13))
            background = rounded(NAVY, 8)
        }
        header.addView(text("MP3 JOINER", 25, Color.WHITE, true))
        header.addView(text("2009 EDITION  //  VERSION 1.0", 11, 0xFF9ED7DF.toInt(), true).apply {
            setPadding(0, dp(4), 0, 0)
        })
        page.addView(header, matchWrap())
        page.addView(text("LOSSLESS AUDIO CONCATENATOR", 12, BLUE, true).apply {
            setPadding(dp(2), dp(13), 0, dp(9))
        })

        val section = panel()
        section.addView(text("01  /  INPUT FILES", 13, NAVY, true))
        countLabel = text("0 TRACKS SELECTED", 11, 0xFF66757C.toInt(), true).apply {
            setPadding(0, dp(5), 0, dp(9))
        }
        section.addView(countLabel)
        val addRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        addRow.addView(button("+ ADD MP3", BLUE).apply { setOnClickListener { chooseAudio() } }, weightParams(1f))
        addRow.addView(button("CLEAR", 0xFF68757A.toInt()).apply {
            setOnClickListener { tracks.clear(); renderTracks(); lastOutputUri = null; shareButton.visibility = View.GONE }
        }, weightParams(0.65f, dp(8)))
        section.addView(addRow)
        trackContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(PALE, 5, 0xFFADB8B4.toInt())
            setPadding(dp(7), dp(5), dp(7), dp(5))
        }
        section.addView(trackContainer, matchWrap().apply { topMargin = dp(10) })
        page.addView(section, matchWrap())

        val outputPanel = panel().apply { setPadding(dp(12), dp(13), dp(12), dp(13)) }
        outputPanel.addView(text("02  /  OUTPUT", 13, NAVY, true))
        outputPanel.addView(text("FILE NAME", 10, 0xFF65737A.toInt(), true).apply {
            setPadding(0, dp(12), 0, dp(4))
        })
        nameInput = EditText(this).apply {
            setSingleLine(true)
            setText("joined_audio")
            textSize = 15f
            setTextColor(INK)
            setPadding(dp(10), 0, dp(10), 0)
            background = rounded(Color.WHITE, 4, 0xFF9DAAA6.toInt())
            hint = "joined_audio"
        }
        outputPanel.addView(nameInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        folderButton = button("CHOOSE DESTINATION FOLDER", 0xFF536D70.toInt()).apply {
            setOnClickListener { chooseFolder() }
        }
        outputPanel.addView(folderButton, matchWrap().apply { topMargin = dp(9) })
        page.addView(outputPanel, matchWrap().apply { topMargin = dp(12) })

        joinButton = button("▶  JOIN MP3 FILES", 0xFF2F755A.toInt()).apply {
            textSize = 15f
            setOnClickListener { joinFiles() }
        }
        page.addView(joinButton, matchWrap().apply { topMargin = dp(13) })
        shareButton = button("↗  SHARE RESULT", BLUE).apply {
            visibility = View.GONE
            setOnClickListener { shareResult() }
        }
        page.addView(shareButton, matchWrap().apply { topMargin = dp(8) })
        statusLabel = text("READY.  SELECT MP3 FILES TO BEGIN.", 11, NAVY, true).apply {
            setPadding(dp(3), dp(14), dp(3), dp(8))
        }
        page.addView(statusLabel)

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = rounded(0xFFE9EDE5.toInt(), 5, 0xFFB7C1B8.toInt())
        }
        info.addView(text("NO RE-ENCODING  •  NO QUALITY LOSS", 11, 0xFF2F755A.toInt(), true))
        info.addView(text("MP3 audio frames are copied as-is. Metadata tags are removed between tracks to avoid interruptions.", 10, 0xFF5C696A.toInt(), false).apply {
            setPadding(0, dp(5), 0, 0)
        })
        page.addView(info, matchWrap().apply { topMargin = dp(8) })
        page.addView(text("RETRO AUDIO TOOLS  /  EST. 2009", 9, 0xFF77827D.toInt(), true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })
        setContentView(scroll)
        renderTracks()
    }

    private fun panel() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(13), dp(12), dp(12))
        background = rounded(0xFFEEF0EA.toInt(), 6, 0xFFB2BCB7.toInt())
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        typeface = Typeface.create("monospace", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun button(label: String, color: Int) = Button(this).apply {
        text = label
        textSize = 12f
        isAllCaps = false
        setTextColor(Color.WHITE)
        typeface = Typeface.create("monospace", Typeface.BOLD)
        setPadding(dp(8), dp(5), dp(8), dp(5))
        minHeight = dp(45)
        background = rounded(color, 5, 0xFF142C40.toInt())
    }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )
    private fun weightParams(weight: Float, left: Int = 0) = LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, weight
    ).apply { if (left > 0) marginStart = left }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun renderTracks() {
        if (!::trackContainer.isInitialized) return
        trackContainer.removeAllViews()
        countLabel.text = "\${tracks.size} TRACK\${if (tracks.size == 1) "" else "S"} SELECTED"
        if (tracks.isEmpty()) {
            trackContainer.addView(text("No files yet. Tap + ADD MP3 or share files here.", 11, 0xFF89938F.toInt(), false).apply {
                setPadding(dp(5), dp(10), dp(5), dp(10))
            })
            return
        }
        tracks.forEachIndexed { index, track ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(3), dp(4), dp(3), dp(4))
            }
            row.addView(text("\${(index + 1).toString().padStart(2, '0')}.", 11, BLUE, true),
                LinearLayout.LayoutParams(dp(29), ViewGroup.LayoutParams.WRAP_CONTENT))
            row.addView(text(track.name, 11, INK, false).apply { maxLines = 2 },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(smallAction("↑") { moveTrack(index, -1) })
            row.addView(smallAction("↓") { moveTrack(index, 1) })
            row.addView(smallAction("×") { tracks.removeAt(index); renderTracks() })
            trackContainer.addView(row)
            if (index != tracks.lastIndex) {
                val line = View(this).apply { setBackgroundColor(0xFFD8DFD9.toInt()) }
                trackContainer.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            }
        }
    }

    private fun smallAction(symbol: String, action: () -> Unit) = text(symbol, 14, BLUE, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(7), dp(2), dp(7), dp(2))
        setOnClickListener { action() }
    }

    private fun moveTrack(index: Int, direction: Int) {
        val target = index + direction
        if (target !in tracks.indices) return
        val item = tracks.removeAt(index)
        tracks.add(target, item)
        renderTracks()
    }

    private fun chooseAudio() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/mpeg"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(picker, REQUEST_PICK_AUDIO)
    }

    private fun chooseFolder() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(picker, REQUEST_PICK_FOLDER)
    }

    @Deprecated("Handled through the Storage Access Framework result callbacks")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            REQUEST_PICK_AUDIO -> {
                val uris = linkedSetOf<Uri>()
                data.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(uris::add)
                }
                data.data?.let(uris::add)
                val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                uris.forEach { uri ->
                    try { contentResolver.takePersistableUriPermission(uri, flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    catch (_: Exception) { /* Some third-party providers issue non-persistable grants. */ }
                    addTrack(uri)
                }
                renderTracks()
                statusLabel.text = if (tracks.isEmpty()) "NO MP3 FILES SELECTED." else "\${tracks.size} TRACK(S) READY. CHECK THE ORDER BELOW."
            }
            REQUEST_PICK_FOLDER -> {
                val uri = data.data ?: return
                val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) { }
                destinationTree = uri
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_FOLDER, uri.toString()).apply()
                refreshFolderLabel()
            }
        }
    }

    private fun addTrack(uri: Uri) {
        if (tracks.any { it.uri == uri }) return
        val name = try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) { null } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "audio.mp3"
        tracks.add(Track(uri, name))
        lastOutputUri = null
        if (::shareButton.isInitialized) shareButton.visibility = View.GONE
    }

    private fun handleIncomingIntent(source: Intent?) {
        if (source == null) return
        val incoming = linkedSetOf<Uri>()
        source.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(incoming::add)
        }
        when (source.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val uri = source.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                uri?.let(incoming::add)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val list = source.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                list?.forEach(incoming::add)
            }
        }
        incoming.forEach(::addTrack)
        if (incoming.isNotEmpty()) {
            renderTracks()
            statusLabel.text = "FILES RECEIVED FROM ANOTHER APP. READY TO JOIN."
        }
    }

    private fun refreshFolderLabel() {
        val folderName = destinationTree?.let { DocumentFile.fromTreeUri(this, it)?.name }
        folderButton.text = if (folderName.isNullOrBlank()) "CHOOSE DESTINATION FOLDER" else "FOLDER: $folderName"
    }

    private fun joinFiles() {
        if (working) return
        if (tracks.isEmpty()) {
            toast("Add at least one MP3 file first.")
            return
        }
        val tree = destinationTree
        if (tree == null) {
            toast("Choose a destination folder first.")
            chooseFolder()
            return
        }
        var baseName = nameInput.text.toString().trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim('.', ' ')
        if (baseName.isBlank()) baseName = "joined_audio"
        if (!baseName.lowercase().endsWith(".mp3")) baseName += ".mp3"
        val selected = tracks.toList()
        working = true
        joinButton.isEnabled = false
        shareButton.visibility = View.GONE
        statusLabel.text = "WORKING… COPYING MP3 FRAMES WITHOUT RE-ENCODING."

        worker.execute {
            var created: DocumentFile? = null
            try {
                val folder = DocumentFile.fromTreeUri(this, tree)
                    ?: throw IllegalStateException("The selected folder is no longer available.")
                if (!folder.canWrite()) throw IllegalStateException("The selected folder is read-only.")
                val safeName = uniqueName(folder, baseName)
                val outputFile = folder.createFile("audio/mpeg", safeName)
                    ?: throw IllegalStateException("Could not create the output file in this folder.")
                created = outputFile
                val output = contentResolver.openOutputStream(outputFile.uri, "w")
                    ?: throw IllegalStateException("Could not open the output file for writing.")
                BufferedOutputStream(output).use { out ->
                    selected.forEachIndexed { index, track ->
                        mainHandler.post { statusLabel.text = "JOINING \${index + 1}/\${selected.size}: \${track.name}" }
                        contentResolver.openInputStream(track.uri)?.use { source ->
                            copyMp3Frames(source, out)
                        } ?: throw IllegalStateException("Could not read \${track.name}")
                    }
                    out.flush()
                }
                lastOutputUri = outputFile.uri
                mainHandler.post {
                    working = false
                    joinButton.isEnabled = true
                    shareButton.visibility = View.VISIBLE
                    statusLabel.text = "DONE! SAVED AS $safeName"
                    toast("MP3 file created successfully.")
                }
            } catch (error: Exception) {
                created?.delete()
                mainHandler.post {
                    working = false
                    joinButton.isEnabled = true
                    statusLabel.text = "ERROR: \${error.message ?: "Unknown error"}"
                    toast("Could not join the selected files.")
                }
            }
        }
    }

    private fun uniqueName(folder: DocumentFile, wanted: String): String {
        if (folder.findFile(wanted) == null) return wanted
        val stem = wanted.removeSuffix(".mp3")
        var number = 2
        while (folder.findFile("$stem ($number).mp3") != null) number++
        return "$stem ($number).mp3"
    }

    // Strip only container metadata; actual MPEG audio frames are copied byte-for-byte.
    private fun copyMp3Frames(source: InputStream, destination: java.io.OutputStream) {
        val input = PushbackInputStream(BufferedInputStream(source), 10)
        val header = ByteArray(10)
        var headerCount = 0
        while (headerCount < header.size) {
            val count = input.read(header, headerCount, header.size - headerCount)
            if (count <= 0) break
            headerCount += count
        }
        val isId3 = headerCount == 10 && header[0] == 'I'.code.toByte() &&
            header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()
        if (isId3) {
            val tagSize = ((header[6].toInt() and 0x7F).toLong() shl 21) or
                ((header[7].toInt() and 0x7F).toLong() shl 14) or
                ((header[8].toInt() and 0x7F).toLong() shl 7) or
                (header[9].toInt() and 0x7F).toLong()
            val footerSize = if ((header[5].toInt() and 0x10) != 0) 10L else 0L
            skipFully(input, tagSize + footerSize)
        } else if (headerCount > 0) {
            input.unread(header, 0, headerCount)
        }
        copyWithoutId3v1(input, destination)
    }

    private fun skipFully(input: InputStream, amount: Long) {
        var remaining = amount
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) remaining -= skipped
            else {
                if (input.read() == -1) throw IllegalStateException("Invalid or truncated ID3 tag.")
                remaining--
            }
        }
    }

    private fun copyWithoutId3v1(input: InputStream, destination: java.io.OutputStream) {
        val tail = ByteArray(128)
        var tailSize = 0
        var oldest = 0
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            for (i in 0 until count) {
                val value = buffer[i]
                if (tailSize < tail.size) tail[tailSize++] = value
                else {
                    destination.write(tail[oldest].toInt() and 0xFF)
                    tail[oldest] = value
                    oldest = (oldest + 1) % tail.size
                }
            }
        }
        val hasId3v1 = tailSize == 128 && tail[oldest] == 'T'.code.toByte() &&
            tail[(oldest + 1) % 128] == 'A'.code.toByte() && tail[(oldest + 2) % 128] == 'G'.code.toByte()
        if (!hasId3v1) {
            for (i in 0 until tailSize) destination.write(tail[(oldest + i) % tailSize].toInt() and 0xFF)
        }
    }

    private fun shareResult() {
        val uri = lastOutputUri ?: return toast("Create the joined MP3 first.")
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "joined_audio.mp3"
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(contentResolver, name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Share MP3 file"))
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
