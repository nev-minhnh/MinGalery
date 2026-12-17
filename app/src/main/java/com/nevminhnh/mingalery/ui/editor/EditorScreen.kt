package com.nevminhnh.mingalery.ui.editor

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Filter
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.FilterFrames
import androidx.compose.material.icons.outlined.RotateLeft
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nevminhnh.mingalery.data.MediaItem
import com.nevminhnh.mingalery.edit.Adj
import com.nevminhnh.mingalery.edit.EditState
import com.nevminhnh.mingalery.edit.EditStore
import com.nevminhnh.mingalery.edit.Filters
import com.nevminhnh.mingalery.edit.Frame
import com.nevminhnh.mingalery.edit.Renderer
import com.nevminhnh.mingalery.edit.Stroke
import com.nevminhnh.mingalery.edit.StrokeKind
import com.nevminhnh.mingalery.edit.TextItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

enum class Tool(val label: String, val icon: ImageVector) {
    CROP("Cắt", Icons.Outlined.Crop),
    ADJUST("Chỉnh", Icons.Outlined.Tune),
    FILTER("Bộ lọc", Icons.Outlined.Filter),
    AI("AI", Icons.Outlined.AutoAwesome),
    DRAW("Vẽ", Icons.Outlined.Brush),
    TEXT("Chữ", Icons.Outlined.TextFields),
    MOSAIC("Khảm", Icons.Outlined.BlurOn),
    FRAME("Khung", Icons.Outlined.FilterFrames),
}

const val PREVIEW_MAX = 1600

/** Where a bitmap of [bw]×[bh] lands when fitted into [box]. */
fun fitRect(box: IntSize, bw: Int, bh: Int): Rect {
    if (box.width == 0 || bw == 0) return Rect.Zero
    val s = min(box.width.toFloat() / bw, box.height.toFloat() / bh)
    val w = bw * s
    val h = bh * s
    val l = (box.width - w) / 2
    val t = (box.height - h) / 2
    return Rect(l, t, l + w, t + h)
}

val swatches = listOf(
    0xFFFFFFFF, 0xFF000000, 0xFFFF3B30, 0xFFFF9500, 0xFFFFCC00,
    0xFF34C759, 0xFF00C7BE, 0xFF007AFF, 0xFF5856D6, 0xFFFF2D55,
).map { it.toInt() }

/** The editor's undo history plus the bitmaps it renders from. */
class EditorModel(initial: EditState) {
    val history = mutableStateListOf(initial)
    var index by mutableIntStateOf(0)
    val state get() = history[index]

    fun push(s: EditState) {
        if (s == state) return
        while (history.lastIndex > index) history.removeAt(history.lastIndex)
        history += s
        index = history.lastIndex
    }

    /** Replace the current step without a new undo entry (live slider drags). */
    fun live(s: EditState) { history[index] = s }

    fun undo() { if (index > 0) index-- }
    fun redo() { if (index < history.lastIndex) index++ }
}

@Composable
fun EditorScreen(item: MediaItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val recipe = remember(item.id) { EditStore.recipeFor(ctx, item) }
    val source: Uri = recipe?.source ?: item.uri
    val model = remember(item.id) { EditorModel(recipe?.state ?: EditState()) }
    val start = remember(item.id) { model.state }
    val state = model.state

    var tool by remember { mutableStateOf(Tool.ADJUST) }
    var base by remember { mutableStateOf<Bitmap?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var comparing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var askDiscard by remember { mutableStateOf(false) }
    val info = remember(source) { EditStore.exifLine(ctx, source) }

    // Base image for previews: the AI result when there is one, else the source.
    LaunchedEffect(state.basePath, source) {
        base = withContext(Dispatchers.IO) {
            runCatching {
                state.basePath?.let { Renderer.decodeFile(it, PREVIEW_MAX) } ?: Renderer.decode(ctx, source, PREVIEW_MAX)
            }.getOrNull()
        }
    }

    // What the preview shows depends on the tool: crop and AI work on the uncropped image,
    // brushes and text on the picture without its frame.
    val previewState = when (tool) {
        Tool.CROP -> state.copy(crop = floatArrayOf(0f, 0f, 1f, 1f), frame = Frame.NONE, strokes = emptyList(), texts = emptyList())
        Tool.AI -> EditState(basePath = state.basePath)
        Tool.DRAW, Tool.MOSAIC, Tool.TEXT -> state.copy(frame = Frame.NONE)
        else -> state
    }
    LaunchedEffect(base, previewState, info) {
        val b = base ?: return@LaunchedEffect
        delay(30)
        preview = Renderer.render(b, previewState, info)
    }

    DisposableEffect(Unit) {
        onDispose {
            com.nevminhnh.mingalery.edit.AiEngine.release()
            AiState.reset()
        }
    }

    fun close() { if (state != start) askDiscard = true else onClose() }
    BackHandler { close() }

    fun save() {
        busy = "Đang lưu…"
        scope.launch {
            runCatching {
                val full = withContext(Dispatchers.IO) {
                    state.basePath?.let { Renderer.decodeFile(it, 12000) } ?: Renderer.decode(ctx, source, 12000)
                }
                val out = Renderer.render(full, state, info)
                EditStore.save(ctx, out, item, source, state)
            }.onSuccess {
                Toast.makeText(ctx, "Đã lưu bản sao đã chỉnh", Toast.LENGTH_SHORT).show()
                onClose()
            }.onFailure {
                busy = null
                Toast.makeText(ctx, "Không lưu được: ${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        // ---- top bar
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { close() }) { Icon(Icons.Outlined.Close, "Hủy", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { model.undo() }, enabled = model.index > 0) {
                Icon(Icons.AutoMirrored.Filled.Undo, "Hoàn tác", tint = if (model.index > 0) Color.White else Color.Gray)
            }
            IconButton(onClick = { model.redo() }, enabled = model.index < model.history.lastIndex) {
                Icon(Icons.AutoMirrored.Filled.Redo, "Làm lại", tint = if (model.index < model.history.lastIndex) Color.White else Color.Gray)
            }
            Box(
                Modifier.size(48.dp).pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        comparing = true
                        do { val e = awaitPointerEvent() } while (e.changes.any { it.pressed })
                        comparing = false
                    }
                },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Compare, "Giữ để so sánh", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { save() }, enabled = busy == null && state != EditState()) {
                Text("Lưu", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp)
            }
        }

        // ---- canvas
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val shown = if (comparing) base else preview
            if (shown == null) {
                CircularProgressIndicator()
            } else {
                EditCanvas(
                    bitmap = shown,
                    tool = if (comparing) null else tool,
                    model = model,
                    aiOverlay = { box, rect -> AiCanvasOverlay(box, rect) },
                )
            }
            busy?.let {
                Column(
                    Modifier.fillMaxSize().background(Color(0x99000000)),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Text(it, color = Color.White, modifier = Modifier.padding(top = 12.dp))
                }
            }
        }

        // ---- tool panel
        Column(Modifier.fillMaxWidth().background(Color(0xFF111114)).navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(150.dp)) {
                when (tool) {
                    Tool.CROP -> CropPanel(model, base)
                    Tool.ADJUST -> AdjustPanel(model)
                    Tool.FILTER -> FilterPanel(model, base)
                    Tool.DRAW -> BrushPanel(model, mosaic = false)
                    Tool.MOSAIC -> BrushPanel(model, mosaic = true)
                    Tool.TEXT -> TextPanel(model)
                    Tool.FRAME -> FramePanel(model)
                    Tool.AI -> AiPanel(model, source, base, setBusy = { busy = it })
                }
            }
            LazyRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                items(Tool.entries) { t ->
                    val sel = t == tool
                    Column(
                        Modifier.width(64.dp).clip(RoundedCornerShape(12.dp)).clickable { tool = t }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(t.icon, t.label, tint = if (sel) MaterialTheme.colorScheme.primary else Color.White)
                        Text(t.label, fontSize = 11.sp, color = if (sel) MaterialTheme.colorScheme.primary else Color(0xCCFFFFFF))
                    }
                }
            }
        }
    }

    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text("Bỏ thay đổi?") },
            text = { Text("Các chỉnh sửa chưa lưu sẽ mất.") },
            confirmButton = { TextButton(onClick = { askDiscard = false; onClose() }) { Text("Bỏ") } },
            dismissButton = { TextButton(onClick = { askDiscard = false }) { Text("Tiếp tục sửa") } },
        )
    }
}

// ------------------------------------------------------------------ canvas + gestures

/** Holds the brush/text interaction state that lives only while editing. */
object CanvasState {
    var brushKind by mutableStateOf(StrokeKind.PEN)
    var brushColor by mutableIntStateOf(0xFFFF3B30.toInt())
    var brushSize by mutableFloatStateOf(0.012f)
    var mosaicKind by mutableStateOf(StrokeKind.MOSAIC)
    var mosaicSize by mutableFloatStateOf(0.06f)
    var selectedText by mutableIntStateOf(-1)
}

@Composable
private fun EditCanvas(
    bitmap: Bitmap,
    tool: Tool?,
    model: EditorModel,
    aiOverlay: @Composable (IntSize, Rect) -> Unit,
) {
    var box by remember { mutableStateOf(IntSize.Zero) }
    val rect = fitRect(box, bitmap.width, bitmap.height)
    val current = remember { mutableStateListOf<Pair<Float, Float>>() }
    val modelState by rememberUpdatedState(model)
    val rectState by rememberUpdatedState(rect)

    fun norm(o: Offset): Pair<Float, Float> {
        val r = rectState
        return ((o.x - r.left) / r.width).coerceIn(0f, 1f) to ((o.y - r.top) / r.height).coerceIn(0f, 1f)
    }

    Box(Modifier.fillMaxSize().onSizeChanged { box = it }) {
        Image(
            bitmap.asImageBitmap(), null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        when (tool) {
            Tool.DRAW, Tool.MOSAIC -> {
                val mosaic = tool == Tool.MOSAIC
                Canvas(
                    Modifier.fillMaxSize().pointerInput(mosaic) {
                        detectDragGestures(
                            onDragStart = { current.clear(); current += norm(it) },
                            onDrag = { change, _ -> current += norm(change.position) },
                            onDragEnd = {
                                val s = modelState.state
                                val stroke = if (mosaic) {
                                    Stroke(CanvasState.mosaicKind, 0, CanvasState.mosaicSize, current.toList())
                                } else {
                                    Stroke(CanvasState.brushKind, CanvasState.brushColor, CanvasState.brushSize, current.toList())
                                }
                                modelState.push(s.copy(strokes = s.strokes + stroke))
                                current.clear()
                            },
                        )
                    },
                ) {
                    if (current.size > 1) {
                        val r = rectState
                        val w = (if (mosaic) CanvasState.mosaicSize else CanvasState.brushSize) * min(r.width, r.height)
                        val col = if (mosaic) Color(0x88FFFFFF) else Color(CanvasState.brushColor)
                        for (i in 1 until current.size) {
                            val a = current[i - 1]
                            val b = current[i]
                            drawLine(
                                col,
                                Offset(r.left + a.first * r.width, r.top + a.second * r.height),
                                Offset(r.left + b.first * r.width, r.top + b.second * r.height),
                                strokeWidth = w,
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            )
                        }
                    }
                }
            }
            Tool.TEXT -> {
                Box(
                    Modifier.fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures { o ->
                                val (x, y) = norm(o)
                                val texts = modelState.state.texts
                                CanvasState.selectedText = texts.indexOfLast { t ->
                                    abs(t.x - x) < 0.25f && abs(t.y - y) < t.size
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { o ->
                                    val (x, y) = norm(o)
                                    val texts = modelState.state.texts
                                    CanvasState.selectedText = texts.indexOfLast { t -> abs(t.x - x) < 0.25f && abs(t.y - y) < t.size }
                                    if (CanvasState.selectedText >= 0) modelState.push(modelState.state)
                                },
                                onDrag = { change, _ ->
                                    val i = CanvasState.selectedText
                                    val s = modelState.state
                                    if (i in s.texts.indices) {
                                        val (x, y) = norm(change.position)
                                        val list = s.texts.toMutableList()
                                        list[i] = list[i].copy(x = x, y = y)
                                        modelState.live(s.copy(texts = list))
                                    }
                                },
                            )
                        },
                ) {
                    val i = CanvasState.selectedText
                    val texts = model.state.texts
                    if (i in texts.indices) {
                        val t = texts[i]
                        Canvas(Modifier.fillMaxSize()) {
                            val r = rect
                            val hh = t.size * r.height
                            drawRect(
                                Color.White,
                                topLeft = Offset(r.left + t.x * r.width - r.width * 0.25f, r.top + t.y * r.height - hh * 0.8f),
                                size = Size(r.width * 0.5f, hh * 1.6f),
                                style = DrawStroke(width = 2f),
                            )
                        }
                    }
                }
            }
            Tool.CROP -> CropOverlay(model, rect)
            Tool.AI -> aiOverlay(box, rect)
            else -> {}
        }
    }
}

// ------------------------------------------------------------------ crop

private val ratios = listOf("Tự do" to 0f, "Gốc" to -1f, "1:1" to 1f, "4:3" to 4f / 3, "3:4" to 3f / 4, "16:9" to 16f / 9, "9:16" to 9f / 16)

@Composable
private fun CropOverlay(model: EditorModel, rect: Rect) {
    val m by rememberUpdatedState(model)
    val r by rememberUpdatedState(rect)
    var mode by remember { mutableIntStateOf(-1) } // 0..3 corners, 4 move
    Canvas(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { o ->
                    val c = m.state.crop
                    val pts = listOf(c[0] to c[1], c[2] to c[1], c[0] to c[3], c[2] to c[3])
                        .map { Offset(r.left + it.first * r.width, r.top + it.second * r.height) }
                    val near = pts.indexOfFirst { hypot(it.x - o.x, it.y - o.y) < 80f }
                    mode = if (near >= 0) near else 4
                    m.push(m.state)
                },
                onDrag = { change, drag ->
                    val dx = drag.x / r.width
                    val dy = drag.y / r.height
                    val c = m.state.crop.copyOf()
                    val minSize = 0.08f
                    when (mode) {
                        0 -> { c[0] = (c[0] + dx).coerceIn(0f, c[2] - minSize); c[1] = (c[1] + dy).coerceIn(0f, c[3] - minSize) }
                        1 -> { c[2] = (c[2] + dx).coerceIn(c[0] + minSize, 1f); c[1] = (c[1] + dy).coerceIn(0f, c[3] - minSize) }
                        2 -> { c[0] = (c[0] + dx).coerceIn(0f, c[2] - minSize); c[3] = (c[3] + dy).coerceIn(c[1] + minSize, 1f) }
                        3 -> { c[2] = (c[2] + dx).coerceIn(c[0] + minSize, 1f); c[3] = (c[3] + dy).coerceIn(c[1] + minSize, 1f) }
                        else -> {
                            val w = c[2] - c[0]
                            val h = c[3] - c[1]
                            c[0] = (c[0] + dx).coerceIn(0f, 1f - w); c[2] = c[0] + w
                            c[1] = (c[1] + dy).coerceIn(0f, 1f - h); c[3] = c[1] + h
                        }
                    }
                    change.consume()
                    m.live(m.state.copy(crop = c))
                },
            )
        },
    ) {
        val c = model.state.crop
        val l = rect.left + c[0] * rect.width
        val t = rect.top + c[1] * rect.height
        val rr = rect.left + c[2] * rect.width
        val b = rect.top + c[3] * rect.height
        val dim = Color(0x99000000)
        drawRect(dim, Offset(rect.left, rect.top), Size(rect.width, t - rect.top))
        drawRect(dim, Offset(rect.left, b), Size(rect.width, rect.bottom - b))
        drawRect(dim, Offset(rect.left, t), Size(l - rect.left, b - t))
        drawRect(dim, Offset(rr, t), Size(rect.right - rr, b - t))
        drawRect(Color.White, Offset(l, t), Size(rr - l, b - t), style = DrawStroke(width = 3f))
        for (i in 1..2) {
            drawLine(Color(0x88FFFFFF), Offset(l + (rr - l) * i / 3, t), Offset(l + (rr - l) * i / 3, b), 1f)
            drawLine(Color(0x88FFFFFF), Offset(l, t + (b - t) * i / 3), Offset(rr, t + (b - t) * i / 3), 1f)
        }
        listOf(Offset(l, t), Offset(rr, t), Offset(l, b), Offset(rr, b)).forEach { drawCircle(Color.White, 12f, it) }
    }
}

@Composable
private fun CropPanel(model: EditorModel, base: Bitmap?) {
    val s = model.state
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.SpaceEvenly) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { model.push(s.copy(rotation = (s.rotation + 270) % 360, crop = floatArrayOf(0f, 0f, 1f, 1f))) }) {
                Icon(Icons.Outlined.RotateLeft, "Xoay", tint = Color.White)
            }
            IconButton(onClick = { model.push(s.copy(flipH = !s.flipH)) }) { Icon(Icons.Outlined.Flip, "Lật", tint = Color.White) }
            Text("Thẳng ${"%.1f".format(s.straighten)}°", color = Color.White, fontSize = 12.sp, modifier = Modifier.width(84.dp))
            Slider(
                value = s.straighten, onValueChange = { model.live(s.copy(straighten = it)) },
                onValueChangeFinished = { model.push(model.state) },
                valueRange = -45f..45f, modifier = Modifier.weight(1f),
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ratios) { (name, ratio) ->
                FilterChip(
                    selected = false,
                    onClick = {
                        if (ratio == 0f) return@FilterChip
                        val b = base ?: return@FilterChip
                        val quarter = s.rotation % 180 != 0
                        val iw = if (quarter) b.height else b.width
                        val ih = if (quarter) b.width else b.height
                        val target = if (ratio < 0) iw.toFloat() / ih else ratio
                        val imgRatio = iw.toFloat() / ih
                        val (w, h) = if (target > imgRatio) 1f to imgRatio / target else target / imgRatio to 1f
                        model.push(s.copy(crop = floatArrayOf((1 - w) / 2, (1 - h) / 2, (1 + w) / 2, (1 + h) / 2)))
                    },
                    label = { Text(name) },
                )
            }
            item {
                TextButton(onClick = {
                    model.push(s.copy(rotation = 0, flipH = false, straighten = 0f, crop = floatArrayOf(0f, 0f, 1f, 1f)))
                }) { Text("Đặt lại") }
            }
        }
    }
}

// ------------------------------------------------------------------ adjust / filter

@Composable
private fun AdjustPanel(model: EditorModel) {
    var key by remember { mutableStateOf(Adj.EXPOSURE) }
    val s = model.state
    val v = s.adjust[key] ?: 0f
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.SpaceEvenly) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${(v * 100).toInt()}", color = Color.White, modifier = Modifier.width(40.dp), textAlign = TextAlign.Center)
            Slider(
                value = v,
                onValueChange = { model.live(s.copy(adjust = s.adjust + (key to it))) },
                onValueChangeFinished = { model.push(model.state) },
                valueRange = -1f..1f, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { model.push(s.copy(adjust = s.adjust - key)) }) { Text("0") }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Adj.all) { (k, name) ->
                val changed = (s.adjust[k] ?: 0f) != 0f
                FilterChip(
                    selected = k == key, onClick = { key = k },
                    label = { Text(if (changed) "$name •" else name) },
                )
            }
        }
    }
}

@Composable
private fun FilterPanel(model: EditorModel, base: Bitmap?) {
    val s = model.state
    val thumbs = remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    LaunchedEffect(base) {
        val b = base ?: return@LaunchedEffect
        val small = withContext(Dispatchers.Default) {
            val k = 140f / maxOf(b.width, b.height)
            Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true)
        }
        val out = HashMap<String, Bitmap>()
        for (f in Filters.all) {
            out[f.id] = Renderer.render(small, EditState(filter = f.id), null)
            thumbs.value = HashMap(out)
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.SpaceEvenly) {
        if (s.filter != "none") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${(s.filterAmount * 100).toInt()}%", color = Color.White, modifier = Modifier.width(48.dp))
                Slider(
                    value = s.filterAmount, onValueChange = { model.live(s.copy(filterAmount = it)) },
                    onValueChangeFinished = { model.push(model.state) }, modifier = Modifier.weight(1f),
                )
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(Filters.all) { f ->
                val sel = f.id == s.filter
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable {
                    model.push(s.copy(filter = f.id, filterAmount = 1f))
                }) {
                    val t = thumbs.value[f.id]
                    Box(
                        Modifier.size(64.dp).clip(RoundedCornerShape(12.dp))
                            .border(if (sel) 2.dp else 0.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                            .background(Color.DarkGray),
                    ) {
                        if (t != null) Image(t.asImageBitmap(), f.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Text(f.name, fontSize = 11.sp, color = if (sel) MaterialTheme.colorScheme.primary else Color.White)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ brushes, text, frame

@Composable
private fun Swatches(selected: Int, onPick: (Int) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(swatches) { c ->
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(Color(c))
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { onPick(c) },
            )
        }
    }
}

@Composable
private fun BrushPanel(model: EditorModel, mosaic: Boolean) {
    val s = model.state
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.SpaceEvenly) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (mosaic) {
                FilterChip(CanvasState.mosaicKind == StrokeKind.MOSAIC, { CanvasState.mosaicKind = StrokeKind.MOSAIC }, { Text("Khảm") })
                FilterChip(CanvasState.mosaicKind == StrokeKind.BLUR, { CanvasState.mosaicKind = StrokeKind.BLUR }, { Text("Làm mờ") })
            } else {
                FilterChip(CanvasState.brushKind == StrokeKind.PEN, { CanvasState.brushKind = StrokeKind.PEN }, { Text("Bút") })
                FilterChip(CanvasState.brushKind == StrokeKind.MARKER, { CanvasState.brushKind = StrokeKind.MARKER }, { Text("Bút dạ") })
            }
            Spacer(Modifier.weight(1f))
            val mine = s.strokes.lastOrNull { (it.kind == StrokeKind.MOSAIC || it.kind == StrokeKind.BLUR) == mosaic }
            TextButton(onClick = { if (mine != null) model.push(s.copy(strokes = s.strokes - mine)) }, enabled = mine != null) {
                Text("Xóa nét cuối")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Cỡ", color = Color.White, modifier = Modifier.width(32.dp))
            if (mosaic) {
                Slider(CanvasState.mosaicSize, { CanvasState.mosaicSize = it }, valueRange = 0.02f..0.15f, modifier = Modifier.weight(1f))
            } else {
                Slider(CanvasState.brushSize, { CanvasState.brushSize = it }, valueRange = 0.003f..0.05f, modifier = Modifier.weight(1f))
            }
        }
        if (!mosaic) Swatches(CanvasState.brushColor) { CanvasState.brushColor = it }
    }
}

@Composable
private fun TextPanel(model: EditorModel) {
    val s = model.state
    var dialog by remember { mutableStateOf(false) }
    var editIndex by remember { mutableIntStateOf(-1) }
    var draft by remember { mutableStateOf("") }
    val i = CanvasState.selectedText
    val sel = s.texts.getOrNull(i)
    fun update(f: (TextItem) -> TextItem) = s.texts.mapIndexed { j, t -> if (j == i) f(t) else t }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.SpaceEvenly) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { draft = ""; editIndex = -1; dialog = true }) { Text("+ Thêm chữ") }
            if (sel != null) {
                TextButton(onClick = { draft = sel.text; editIndex = i; dialog = true }) { Text("Sửa") }
                TextButton(onClick = {
                    model.push(s.copy(texts = s.texts.filterIndexed { j, _ -> j != i })); CanvasState.selectedText = -1
                }) { Text("Xóa") }
                Spacer(Modifier.weight(1f))
                Text("Nền", color = Color.White, fontSize = 12.sp)
                Switch(sel.background, { b -> model.push(s.copy(texts = update { it.copy(background = b) })) })
            }
        }
        if (sel != null) {
            Slider(
                sel.size, { v -> model.live(s.copy(texts = update { it.copy(size = v) })) },
                onValueChangeFinished = { model.push(model.state) }, valueRange = 0.02f..0.2f,
            )
            Swatches(sel.color) { c -> model.push(s.copy(texts = update { it.copy(color = c) })) }
        } else {
            Text("Chạm vào chữ để chọn, kéo để di chuyển.", color = Color.Gray, fontSize = 12.sp)
        }
    }
    if (dialog) {
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text(if (editIndex >= 0) "Sửa chữ" else "Thêm chữ") },
            text = { OutlinedTextField(draft, { draft = it }) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = false
                    if (draft.isBlank()) return@TextButton
                    if (editIndex in s.texts.indices) {
                        model.push(s.copy(texts = s.texts.mapIndexed { j, t -> if (j == editIndex) t.copy(text = draft) else t }))
                    } else {
                        model.push(s.copy(texts = s.texts + TextItem(draft, 0.5f, 0.5f, 0.06f, 0xFFFFFFFF.toInt(), false)))
                        CanvasState.selectedText = s.texts.size
                    }
                }) { Text("Xong") }
            },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text("Hủy") } },
        )
    }
}

@Composable
private fun FramePanel(model: EditorModel) {
    val s = model.state
    val frames = listOf(Frame.NONE to "Không", Frame.WHITE to "Viền trắng", Frame.BLACK to "Viền đen", Frame.BLUR to "Nền mờ", Frame.INFO to "Thông số máy")
    Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(frames) { (f, name) -> FilterChip(s.frame == f, { model.push(s.copy(frame = f)) }, { Text(name) }) }
        }
    }
}
