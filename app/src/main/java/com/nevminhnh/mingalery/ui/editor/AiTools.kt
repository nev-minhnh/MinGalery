package com.nevminhnh.mingalery.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nevminhnh.mingalery.edit.AiEngine
import com.nevminhnh.mingalery.edit.AiEngine.scaledTo
import com.nevminhnh.mingalery.edit.EditStore
import com.nevminhnh.mingalery.edit.Renderer
import com.nevminhnh.mingalery.edit.Stroke
import com.nevminhnh.mingalery.edit.StrokeKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AiMode(val label: String) {
    ERASE("Xóa vật thể"), UPSCALE("Nâng nét 4K"), GLOW("Portrait Glow"),
    BOKEH("Xóa phông"), BEAUTY("Làm đẹp"), AUTO("Tự động"),
}

private val lightColors = listOf(
    "Trắng" to 0xFFFFFFFF.toInt(), "Ấm" to 0xFFFFC98A.toInt(),
    "Lạnh" to 0xFFA8CFFF.toInt(), "Hồng" to 0xFFFFB3C8.toInt(),
)

/** Interaction state shared by the AI panel and the canvas overlay. */
object AiState {
    var mode by mutableStateOf(AiMode.ERASE)
    val erase = mutableStateListOf<Stroke>()
    var eraseSize by mutableFloatStateOf(0.05f)
    var lightX by mutableFloatStateOf(-0.6f)
    var lightY by mutableFloatStateOf(-0.5f)
    var intensity by mutableFloatStateOf(0.6f)
    var lightColor by mutableStateOf(0xFFFFFFFF.toInt())
    var dim by mutableFloatStateOf(0.35f)
    var focusX by mutableFloatStateOf(0.5f)
    var focusY by mutableFloatStateOf(0.5f)
    var bokeh by mutableFloatStateOf(0.6f)
    var beauty by mutableFloatStateOf(0.5f)
    var analysis by mutableStateOf<AiEngine.Analysis?>(null)
    var analysedBase: Bitmap? = null
    var live by mutableStateOf<Bitmap?>(null)

    fun reset() {
        erase.clear(); analysis = null; analysedBase = null; live = null
    }

    fun light() = AiEngine.Light(lightX, lightY, intensity, lightColor, dim)
}

private suspend fun saveBase(ctx: Context, bmp: Bitmap): String = withContext(Dispatchers.IO) {
    val f = EditStore.newBaseFile(ctx)
    f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 97, it) }
    f.absolutePath
}

@Composable
fun AiPanel(model: EditorModel, source: Uri, base: Bitmap?, setBusy: (String?) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val mode = AiState.mode
    val needsAnalysis = mode == AiMode.GLOW || mode == AiMode.BOKEH || mode == AiMode.BEAUTY

    LaunchedEffect(mode, base) {
        if (base !== AiState.analysedBase) { AiState.analysis = null; AiState.live = null }
        if (needsAnalysis && base != null && AiState.analysis == null) {
            setBusy("Đang phân tích ảnh…")
            runCatching { AiEngine.analyse(ctx, base) }
                .onSuccess { AiState.analysis = it; AiState.analysedBase = base }
                .onFailure { Toast.makeText(ctx, "Không phân tích được: ${it.message}", Toast.LENGTH_LONG).show() }
            setBusy(null)
        }
        if (!needsAnalysis) AiState.live = null
    }

    // Live preview at screen resolution.
    val a = AiState.analysis
    LaunchedEffect(mode, a, AiState.lightX, AiState.lightY, AiState.intensity, AiState.lightColor, AiState.dim,
        AiState.focusX, AiState.focusY, AiState.bokeh, AiState.beauty) {
        val b = base ?: return@LaunchedEffect
        if (a == null || !needsAnalysis) return@LaunchedEffect
        delay(60)
        AiState.live = when (mode) {
            AiMode.GLOW -> AiEngine.relight(b, a, AiState.light())
            AiMode.BOKEH -> AiEngine.bokeh(b, a, AiState.focusX, AiState.focusY, AiState.bokeh)
            AiMode.BEAUTY -> AiEngine.beautify(b, a, AiState.beauty)
            else -> null
        }
    }

    fun apply(label: String, work: suspend (Bitmap) -> Bitmap) {
        setBusy(label)
        scope.launch {
            runCatching {
                val s = model.state
                val full = withContext(Dispatchers.IO) {
                    s.basePath?.let { Renderer.decodeFile(it, 12000) } ?: Renderer.decode(ctx, source, 12000)
                }
                val out = work(full)
                saveBase(ctx, out)
            }.onSuccess { path ->
                model.push(model.state.copy(basePath = path))
                AiState.erase.clear()
                AiState.live = null
            }.onFailure {
                Toast.makeText(ctx, "Lỗi AI: ${it.message}", Toast.LENGTH_LONG).show()
            }
            setBusy(null)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.SpaceEvenly) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(AiMode.entries) { m -> FilterChip(m == mode, { AiState.mode = m }, { Text(m.label) }) }
        }
        when (mode) {
            AiMode.ERASE -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tô lên vật cần xóa", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.width(96.dp))
                Slider(AiState.eraseSize, { AiState.eraseSize = it }, valueRange = 0.015f..0.15f, modifier = Modifier.weight(1f))
                TextButton(onClick = { AiState.erase.clear() }, enabled = AiState.erase.isNotEmpty()) { Text("Xóa nét") }
                Button(onClick = {
                    val strokes = AiState.erase.toList()
                    apply("Đang xóa vật thể…") { full ->
                        AiEngine.erase(ctx, full, AiEngine.strokeMask(strokes, full.width, full.height))
                    }
                }, enabled = AiState.erase.isNotEmpty()) { Text("Xóa") }
            }
            AiMode.UPSCALE -> Row(verticalAlignment = Alignment.CenterVertically) {
                val b = base
                Text(
                    "Làm nét và tăng độ phân giải tới 4K–5K. Mất khoảng 10–40 giây.",
                    color = Color.Gray, fontSize = 12.sp, modifier = Modifier.weight(1f),
                )
                Button(onClick = {
                    apply("Đang nâng nét…") { full ->
                        AiEngine.upscale(ctx, full) { p -> setBusy("Đang nâng nét… ${(p * 100).toInt()}%") }
                    }
                }, enabled = b != null) { Text("Nâng nét") }
            }
            AiMode.GLOW -> Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Sáng", color = Color.White, fontSize = 12.sp, modifier = Modifier.width(40.dp))
                    Slider(AiState.intensity, { AiState.intensity = it }, modifier = Modifier.weight(1f))
                    Text("Nền", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp).width(32.dp))
                    Slider(AiState.dim, { AiState.dim = it }, valueRange = 0f..0.8f, modifier = Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    lightColors.forEach { (name, c) ->
                        Box(
                            Modifier.size(26.dp).background(Color(c), CircleShape)
                                .border(if (AiState.lightColor == c) 3.dp else 1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                .clickable { AiState.lightColor = c },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = {
                        val an = AiState.analysis ?: return@Button
                        val light = AiState.light()
                        apply("Đang đánh sáng…") { full -> AiEngine.relight(full, an.scaledTo(full.width, full.height), light) }
                    }, enabled = AiState.analysis != null) { Text("Áp dụng") }
                }
            }
            AiMode.BOKEH -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Chạm để lấy nét", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.width(84.dp))
                Slider(AiState.bokeh, { AiState.bokeh = it }, modifier = Modifier.weight(1f))
                Button(onClick = {
                    val an = AiState.analysis ?: return@Button
                    val fx = AiState.focusX; val fy = AiState.focusY; val st = AiState.bokeh
                    apply("Đang xóa phông…") { full -> AiEngine.bokeh(full, an.scaledTo(full.width, full.height), fx, fy, st) }
                }, enabled = AiState.analysis != null) { Text("Áp dụng") }
            }
            AiMode.BEAUTY -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Mịn da", color = Color.White, fontSize = 12.sp, modifier = Modifier.width(48.dp))
                Slider(AiState.beauty, { AiState.beauty = it }, modifier = Modifier.weight(1f))
                Button(onClick = {
                    val an = AiState.analysis ?: return@Button
                    val st = AiState.beauty
                    apply("Đang làm đẹp…") { full -> AiEngine.beautify(full, an.scaledTo(full.width, full.height), st) }
                }, enabled = AiState.analysis != null) { Text("Áp dụng") }
            }
            AiMode.AUTO -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tự chỉnh phơi sáng, tương phản và màu; chỉnh tiếp được ở mục Chỉnh.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Button(onClick = {
                    val b = base ?: return@Button
                    val s = model.state
                    model.push(s.copy(adjust = s.adjust + AiEngine.autoAdjust(b)))
                }) { Text("Tự động") }
            }
        }
    }
}

/** Drawn over the (uncropped) base image while the AI tab is open. */
@Composable
fun AiCanvasOverlay(box: IntSize, rect: Rect) {
    val mode = AiState.mode
    AiState.live?.let {
        Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
    }
    fun norm(o: Offset) = ((o.x - rect.left) / rect.width).coerceIn(0f, 1f) to ((o.y - rect.top) / rect.height).coerceIn(0f, 1f)
    when (mode) {
        AiMode.ERASE -> {
            val current = remember { mutableStateListOf<Pair<Float, Float>>() }
            Canvas(
                Modifier.fillMaxSize().pointerInput(rect) {
                    detectDragGestures(
                        onDragStart = { current.clear(); current += norm(it) },
                        onDrag = { c, _ -> current += norm(c.position) },
                        onDragEnd = {
                            AiState.erase += Stroke(StrokeKind.PEN, 0, AiState.eraseSize, current.toList())
                            current.clear()
                        },
                    )
                },
            ) {
                val all = AiState.erase.map { it.points to it.width } + listOf(current.toList() to AiState.eraseSize)
                for ((pts, wN) in all) {
                    val w = wN * minOf(rect.width, rect.height)
                    for (i in 1 until pts.size) {
                        drawLine(
                            Color(0x88FF3B30),
                            Offset(rect.left + pts[i - 1].first * rect.width, rect.top + pts[i - 1].second * rect.height),
                            Offset(rect.left + pts[i].first * rect.width, rect.top + pts[i].second * rect.height),
                            strokeWidth = w, cap = StrokeCap.Round,
                        )
                    }
                    if (pts.size == 1) drawCircle(Color(0x88FF3B30), w / 2, Offset(rect.left + pts[0].first * rect.width, rect.top + pts[0].second * rect.height))
                }
            }
        }
        AiMode.GLOW -> Canvas(
            Modifier.fillMaxSize().pointerInput(rect) {
                detectDragGestures { c, _ ->
                    val (x, y) = norm(c.position)
                    AiState.lightX = x * 2 - 1
                    AiState.lightY = y * 2 - 1
                }
            },
        ) {
            val p = Offset(rect.left + (AiState.lightX + 1) / 2 * rect.width, rect.top + (AiState.lightY + 1) / 2 * rect.height)
            drawCircle(Color(AiState.lightColor), 22f, p)
            drawCircle(Color.White, 26f, p, style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
        }
        AiMode.BOKEH -> Canvas(
            Modifier.fillMaxSize().pointerInput(rect) {
                detectTapGestures { o -> val (x, y) = norm(o); AiState.focusX = x; AiState.focusY = y }
            },
        ) {
            val p = Offset(rect.left + AiState.focusX * rect.width, rect.top + AiState.focusY * rect.height)
            drawCircle(Color.White, 34f, p, style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
        }
        else -> {}
    }
}
