package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.Base64
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.PhononDownloadRepository
import com.example.data.model.EngineStatus
import com.example.data.model.PhononModelSpec
import com.example.data.model.SavedClip
import com.example.data.model.SynthesisMetrics
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Request
import org.json.JSONObject

interface SystemTtsStreamReceiver {
  fun onAudioStart(sampleRate: Int)
  fun onPcmChunk(pcm16Bytes: ByteArray)
  fun onComplete()
  fun onError(message: String)
}

@OptIn(ExperimentalCoroutinesApi::class)
class PhononRuntimeEngine(
  private val context: Context,
  private val repository: PhononDownloadRepository,
) {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val audioDispatcher = Dispatchers.IO.limitedParallelism(1)
  private val audioPlayer = NativePcmAudioPlayer()

  @Volatile
  private var onClipSavedListener: ((SavedClip) -> Unit)? = null

  private var webView: WebView? = null
  private var bridgeReady = false
  private var pendingLoadRequest: ModelLoadRequest? = null

  private data class ModelLoadRequest(
    val spec: PhononModelSpec,
    val languageCode: String,
    val accelMode: String,
    val cpuThreads: Int,
    val warmupEnabled: Boolean,
    val latch: CountDownLatch? = null,
  )

  private val requestCounter = AtomicLong(0L)

  @Volatile
  private var activeRequestId: Long = -1L

  @Volatile
  private var activeSynthStartedAtMs: Long = 0L

  @Volatile
  private var activeFirstChunkAtMs: Long? = null

  @Volatile
  private var activeTotalSamples: Long = 0L

  @Volatile
  private var activeStreamOpened: Boolean = false

  @Volatile
  private var activeText: String = ""

  @Volatile
  private var activeModelSpec: PhononModelSpec? = null

  @Volatile
  private var activeLanguageCode: String = "en"

  @Volatile
  private var activeVoiceName: String = "Reuben"

  @Volatile
  private var activeSpeed: Float = 1.0f

  @Volatile
  private var systemReceiver: SystemTtsStreamReceiver? = null

  @Volatile
  private var systemStreamStarted: Boolean = false

  @Volatile
  private var systemCompletionLatch: CountDownLatch? = null

  @Volatile
  private var activeModelLoadLatch: CountDownLatch? = null

  private var clipPlaybackJob: Job? = null

  private val _engineStatus = MutableStateFlow<EngineStatus>(EngineStatus.NoModel)
  val engineStatus: StateFlow<EngineStatus> = _engineStatus.asStateFlow()

  private val _runtimeBackend = MutableStateFlow("WASM SIMD")
  val runtimeBackend: StateFlow<String> = _runtimeBackend.asStateFlow()

  private val _waveformBars = MutableStateFlow(List(WAVEFORM_BAR_COUNT) { 0.08f })
  val waveformBars: StateFlow<List<Float>> = _waveformBars.asStateFlow()

  private val _metrics = MutableStateFlow(SynthesisMetrics())
  val metrics: StateFlow<SynthesisMetrics> = _metrics.asStateFlow()

  private val _playingClipId = MutableStateFlow<String?>(null)
  val playingClipId: StateFlow<String?> = _playingClipId.asStateFlow()

  private val _clipProgress = MutableStateFlow(0f)
  val clipProgress: StateFlow<Float> = _clipProgress.asStateFlow()

  private val _lastClip = MutableStateFlow<SavedClip?>(null)
  val lastClip: StateFlow<SavedClip?> = _lastClip.asStateFlow()

  fun setOnClipSavedListener(listener: ((SavedClip) -> Unit)?) {
    onClipSavedListener = listener
  }

  fun setNoModelState() {
    _engineStatus.value = EngineStatus.NoModel
  }

  fun loadModel(
    spec: PhononModelSpec,
    languageCode: String,
    accelMode: String = "cpu",
    cpuThreads: Int = 0,
    warmupEnabled: Boolean = true,
  ) {
    scope.launch(Dispatchers.Main) {
      if (!repository.isModelDownloaded(spec)) {
        _engineStatus.value = EngineStatus.NoModel
        return@launch
      }
      activeModelSpec = spec
      activeLanguageCode = languageCode
      _engineStatus.value = EngineStatus.LoadingModel(spec.name)
      ensureWebViewInitialized()
      val request = ModelLoadRequest(spec, languageCode, accelMode, cpuThreads, warmupEnabled)
      if (!bridgeReady) {
        pendingLoadRequest = request
        return@launch
      }
      dispatchLoadModelToJs(request)
    }
  }

  /**
   * Blocking helper used by Android's TextToSpeechService background binder thread to load
   * a model if needed and stream raw PCM16 chunks straight into Android's SynthesisCallback.
   */
  fun synthesizeForSystemServiceBlocking(
    spec: PhononModelSpec,
    languageCode: String,
    text: String,
    voiceId: String,
    temperature: Float,
    accelMode: String,
    cpuThreads: Int,
    warmupEnabled: Boolean,
    receiver: SystemTtsStreamReceiver,
  ) {
    val cleanText = text.trim()
    if (cleanText.isEmpty()) {
      receiver.onComplete()
      return
    }

    val currentStatus = _engineStatus.value
    val needsLoad = activeModelSpec?.id != spec.id ||
      activeLanguageCode != languageCode ||
      currentStatus !is EngineStatus.Ready

    if (needsLoad) {
      val loadLatch = CountDownLatch(1)
      activeModelLoadLatch = loadLatch
      scope.launch(Dispatchers.Main) {
        activeModelSpec = spec
        activeLanguageCode = languageCode
        _engineStatus.value = EngineStatus.LoadingModel(spec.name)
        ensureWebViewInitialized()
        val request = ModelLoadRequest(spec, languageCode, accelMode, cpuThreads, warmupEnabled, loadLatch)
        if (!bridgeReady) {
          pendingLoadRequest = request
        } else {
          dispatchLoadModelToJs(request)
        }
      }
      val loaded = loadLatch.await(45, TimeUnit.SECONDS)
      activeModelLoadLatch = null
      if (!loaded || _engineStatus.value !is EngineStatus.Ready) {
        receiver.onError("Phonon model failed to load in time.")
        return
      }
    }

    val doneLatch = CountDownLatch(1)
    systemCompletionLatch = doneLatch
    systemReceiver = receiver
    systemStreamStarted = false

    val reqId = requestCounter.incrementAndGet()
    activeRequestId = reqId
    activeSynthStartedAtMs = System.currentTimeMillis()
    activeFirstChunkAtMs = null
    activeTotalSamples = 0L
    activeText = cleanText

    scope.launch(Dispatchers.Main) {
      val js = "window.phononBridge && window.phononBridge.synthesize(" +
        "$reqId, ${JSONObject.quote(cleanText)}, ${JSONObject.quote(voiceId)}, $temperature);"
      webView?.evaluateJavascript(js, null)
    }

    doneLatch.await(180, TimeUnit.SECONDS)
    if (systemReceiver === receiver) {
      systemReceiver = null
      systemCompletionLatch = null
    }
  }

  fun synthesize(
    text: String,
    voiceId: String,
    voiceName: String,
    temperature: Float,
    playbackSpeed: Float,
  ) {
    val cleanText = text.trim()
    if (cleanText.isEmpty()) return

    val spec = activeModelSpec
    if (spec == null || (_engineStatus.value !is EngineStatus.Ready && _engineStatus.value !is EngineStatus.Synthesizing)) {
      _engineStatus.value = EngineStatus.Error("Download and load a Phonon model before speaking.")
      return
    }

    scope.launch(Dispatchers.Main) {
      stopPlaybackAndSynthesis()
      val reqId = requestCounter.incrementAndGet()
      activeRequestId = reqId
      activeSynthStartedAtMs = System.currentTimeMillis()
      activeFirstChunkAtMs = null
      activeTotalSamples = 0L
      activeStreamOpened = false
      activeText = cleanText
      activeVoiceName = voiceName
      activeSpeed = playbackSpeed
      systemReceiver = null

      _waveformBars.value = List(WAVEFORM_BAR_COUNT) { 0.1f }
      _metrics.value = SynthesisMetrics(sampleRate = 24000)
      _engineStatus.value = EngineStatus.Synthesizing(
        modelName = spec.shortName,
        ttfaMs = null,
        generatedAudioMs = 0L,
        rtf = null,
      )

      val js = "window.phononBridge && window.phononBridge.synthesize(" +
        "$reqId, ${JSONObject.quote(cleanText)}, ${JSONObject.quote(voiceId)}, $temperature);"
      webView?.evaluateJavascript(js, null)
    }
  }

  fun stopPlaybackAndSynthesis() {
    activeRequestId = -1L
    clipPlaybackJob?.cancel()
    clipPlaybackJob = null
    _playingClipId.value = null
    _clipProgress.value = 0f

    systemReceiver = null
    systemCompletionLatch?.countDown()
    systemCompletionLatch = null

    scope.launch(Dispatchers.Main) {
      webView?.evaluateJavascript("window.phononBridge && window.phononBridge.cancel();", null)
    }
    scope.launch(audioDispatcher) {
      audioPlayer.stopAll()
    }
    _waveformBars.value = List(WAVEFORM_BAR_COUNT) { 0.08f }

    val current = _engineStatus.value
    val spec = activeModelSpec
    if (current is EngineStatus.Synthesizing && spec != null) {
      _engineStatus.value = EngineStatus.Ready(spec.id, spec.name, _metrics.value.sampleRate)
    }
  }

  fun playClip(clip: SavedClip, speed: Float) {
    if (_playingClipId.value == clip.id) {
      stopPlaybackAndSynthesis()
      return
    }
    stopPlaybackAndSynthesis()
    val file = repository.clipFile(clip.fileName)
    if (!file.exists()) return

    _playingClipId.value = clip.id
    _clipProgress.value = 0f
    clipPlaybackJob = scope.launch(audioDispatcher) {
      try {
        audioPlayer.playWavFileBlocking(file, speed) { progress, rms ->
          _clipProgress.value = progress
          pushWaveformSample(rms)
        }
      } finally {
        _playingClipId.value = null
        _clipProgress.value = 0f
        _waveformBars.value = List(WAVEFORM_BAR_COUNT) { 0.08f }
      }
    }
  }

  fun destroy() {
    stopPlaybackAndSynthesis()
    webView?.let { wv ->
      wv.stopLoading()
      wv.removeJavascriptInterface("AndroidPhonon")
      wv.destroy()
    }
    webView = null
    scope.cancel()
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun ensureWebViewInitialized() {
    if (webView != null) return

    val wv = WebView(context.applicationContext).apply {
      // Headless compute-only WebView never renders UI; software layer prevents GPU rendernode probes
      setLayerType(View.LAYER_TYPE_SOFTWARE, null)
      settings.javaScriptEnabled = true
      settings.domStorageEnabled = true
      settings.databaseEnabled = true
      settings.cacheMode = WebSettings.LOAD_DEFAULT
      settings.allowFileAccess = false
      settings.allowContentAccess = false
      addJavascriptInterface(JsBridge(), "AndroidPhonon")

      webChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
          Log.d(TAG, "WebView: ${consoleMessage?.message()}")
          return true
        }
      }

      webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(
          view: WebView?,
          request: WebResourceRequest?,
        ): WebResourceResponse? {
          val uri = request?.url ?: return null
          val host = uri.host ?: return null

          if (request.method.equals("OPTIONS", ignoreCase = true)) {
            val preflightHeaders = mapOf(
              "Access-Control-Allow-Origin" to "*",
              "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS",
              "Access-Control-Allow-Headers" to "*",
              "Cross-Origin-Resource-Policy" to "cross-origin",
            )
            return WebResourceResponse("text/plain", "utf-8", 204, "No Content", preflightHeaders, ByteArrayInputStream(ByteArray(0)))
          }

          if (host == LOCAL_HOST) {
            return serveLocalResource(uri.path.orEmpty())
          }

          if (host == "cdn.jsdelivr.net" || host == "esm.sh" || host == "unpkg.com") {
            return serveCachedRuntimeResource(uri.toString())
          }

          return super.shouldInterceptRequest(view, request)
        }

        override fun onRenderProcessGone(
          view: WebView?,
          detail: RenderProcessGoneDetail?,
        ): Boolean {
          Log.w(TAG, "Phonon WebView render process gone (didCrash=${if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.didCrash() else "unknown"})")
          bridgeReady = false
          webView?.destroy()
          webView = null
          _engineStatus.value = EngineStatus.Error("Speech runtime reset by Android. Tap Retry to reload.")
          return true
        }
      }
    }

    webView = wv
    wv.loadUrl("https://$LOCAL_HOST/index.html")
  }

  private fun dispatchLoadModelToJs(req: ModelLoadRequest) {
    val js = "window.phononBridge && window.phononBridge.loadModel(" +
      "${JSONObject.quote(req.spec.id)}, " +
      "${JSONObject.quote(req.spec.name)}, " +
      "${JSONObject.quote(req.languageCode)}, " +
      "${JSONObject.quote(req.spec.weightFileName)}, " +
      "${JSONObject.quote(req.accelMode)}, " +
      "${req.cpuThreads}, " +
      "${req.warmupEnabled});"
    webView?.evaluateJavascript(js, null)
  }

  private fun serveLocalResource(path: String): WebResourceResponse {
    // COOP + COEP enable crossOriginIsolated (SharedArrayBuffer) for multi-threaded WASM SIMD!
    val pageHeaders = mapOf(
      "Access-Control-Allow-Origin" to "*",
      "Cross-Origin-Opener-Policy" to "same-origin",
      "Cross-Origin-Embedder-Policy" to "require-corp",
      "Cross-Origin-Resource-Policy" to "cross-origin",
      "Cache-Control" to "no-store",
    )
    val assetHeaders = mapOf(
      "Access-Control-Allow-Origin" to "*",
      "Cross-Origin-Resource-Policy" to "cross-origin",
      "Cache-Control" to "no-store",
    )

    if (path == "/index.html" || path == "/" || path.isEmpty()) {
      return runCatching {
        val stream = context.assets.open("phonon_engine.html")
        WebResourceResponse("text/html", "utf-8", 200, "OK", pageHeaders, stream)
      }.getOrElse {
        notFoundResponse(assetHeaders)
      }
    }

    if (path.startsWith("/models/")) {
      val relative = path.removePrefix("/models/")
      val file = safeResolve(repository.modelsRootDir, relative) ?: return notFoundResponse(assetHeaders)
      if (!file.exists() || !file.isFile) return notFoundResponse(assetHeaders)
      return WebResourceResponse(
        mimeTypeFor(file.name),
        null,
        200,
        "OK",
        assetHeaders + ("Content-Length" to file.length().toString()),
        FileInputStream(file),
      )
    }

    if (path.startsWith("/voices/")) {
      val relative = path.removePrefix("/voices/")
      val file = safeResolve(repository.voicesRootDir, relative) ?: return notFoundResponse(assetHeaders)
      if (!file.exists() || !file.isFile) return notFoundResponse(assetHeaders)
      return WebResourceResponse(
        "application/octet-stream",
        null,
        200,
        "OK",
        assetHeaders + ("Content-Length" to file.length().toString()),
        FileInputStream(file),
      )
    }

    return notFoundResponse(assetHeaders)
  }

  private fun serveCachedRuntimeResource(url: String): WebResourceResponse? {
    val key = sha256Hex(url)
    val dataFile = File(repository.runtimeCacheDir, "$key.bin")
    val metaFile = File(repository.runtimeCacheDir, "$key.mime")
    val corsHeaders = mapOf(
      "Access-Control-Allow-Origin" to "*",
      "Cross-Origin-Resource-Policy" to "cross-origin",
    )

    if (dataFile.exists() && dataFile.length() > 0L) {
      val mime = metaFile.takeIf { it.exists() }?.readText()?.trim().orEmpty()
        .ifBlank { mimeTypeFor(url) }
      return WebResourceResponse(
        mime,
        if (mime.startsWith("text/") || mime.contains("javascript")) "utf-8" else null,
        200,
        "OK",
        corsHeaders,
        FileInputStream(dataFile),
      )
    }

    return runCatching {
      val req = Request.Builder()
        .url(url)
        .header("User-Agent", "PhononTTS-Android/1.0")
        .build()
      repository.httpClient.newCall(req).execute().use { response ->
        if (!response.isSuccessful) return null
        val bytes = response.body?.bytes() ?: return null
        val rawContentType = response.header("Content-Type")?.substringBefore(';')?.trim()
        val mime = rawContentType?.takeIf { it.isNotBlank() } ?: mimeTypeFor(url)
        dataFile.writeBytes(bytes)
        metaFile.writeText(mime)
        WebResourceResponse(
          mime,
          if (mime.startsWith("text/") || mime.contains("javascript")) "utf-8" else null,
          200,
          "OK",
          corsHeaders,
          ByteArrayInputStream(bytes),
        )
      }
    }.getOrNull()
  }

  private fun safeResolve(root: File, relativePath: String): File? {
    val canonicalRoot = root.canonicalFile
    val candidate = File(canonicalRoot, relativePath).canonicalFile
    return if (candidate.path.startsWith(canonicalRoot.path + File.separator)) candidate else null
  }

  private fun notFoundResponse(headers: Map<String, String>): WebResourceResponse {
    return WebResourceResponse(
      "text/plain",
      "utf-8",
      404,
      "Not Found",
      headers,
      ByteArrayInputStream("Not found".toByteArray()),
    )
  }

  private fun mimeTypeFor(nameOrUrl: String): String {
    val lower = nameOrUrl.substringBefore('?').lowercase()
    return when {
      lower.endsWith(".wasm") -> "application/wasm"
      lower.endsWith(".js") || lower.endsWith(".mjs") || lower.endsWith("/+esm") -> "application/javascript"
      lower.endsWith(".json") -> "application/json"
      lower.endsWith(".html") -> "text/html"
      else -> "application/octet-stream"
    }
  }

  private fun sha256Hex(value: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
    return digest.joinToString("") { "%02x".format(it) }
  }

  private fun pushWaveformSample(rms: Float) {
    val boosted = (rms * 3.4f).coerceIn(0.08f, 1.0f)
    val prev = _waveformBars.value
    val next = prev.drop(1) + boosted
    _waveformBars.value = next
  }

  private inner class JsBridge {

    @JavascriptInterface
    fun onBridgeReady() {
      scope.launch(Dispatchers.Main) {
        bridgeReady = true
        pendingLoadRequest?.let { req ->
          pendingLoadRequest = null
          dispatchLoadModelToJs(req)
        }
      }
    }

    @JavascriptInterface
    fun onRuntimeLoading(detail: String) {
      scope.launch(Dispatchers.Main) {
        _engineStatus.value = EngineStatus.LoadingRuntime(detail)
      }
    }

    @JavascriptInterface
    fun onRuntimeLog(message: String) {
      Log.d(TAG, "PhononJS: $message")
    }

    @JavascriptInterface
    fun onModelLoaded(modelId: String, modelName: String, sampleRate: Int, backendLabel: String) {
      scope.launch(Dispatchers.Main) {
        _runtimeBackend.value = backendLabel.ifBlank { "WASM SIMD" }
        _metrics.value = _metrics.value.copy(sampleRate = sampleRate)
        _engineStatus.value = EngineStatus.Ready(
          modelId = modelId,
          modelName = modelName,
          sampleRate = sampleRate,
        )
        activeModelLoadLatch?.countDown()
      }
    }

    @JavascriptInterface
    fun onEngineError(message: String) {
      scope.launch(Dispatchers.Main) {
        _engineStatus.value = EngineStatus.Error(message)
        activeModelLoadLatch?.countDown()
      }
    }

    @JavascriptInterface
    fun onPcmChunk(requestId: Long, base64Pcm: String, sampleRate: Int, rms: Float) {
      if (requestId != activeRequestId) return
      val pcmBytes = Base64.decode(base64Pcm, Base64.DEFAULT)

      // Fast direct path for Android system TextToSpeechService
      val sysReceiver = systemReceiver
      if (sysReceiver != null) {
        if (!systemStreamStarted) {
          systemStreamStarted = true
          sysReceiver.onAudioStart(sampleRate)
        }
        sysReceiver.onPcmChunk(pcmBytes)
        return
      }

      val now = System.currentTimeMillis()
      val ttfa = activeFirstChunkAtMs ?: (now - activeSynthStartedAtMs).also {
        activeFirstChunkAtMs = it
      }

      activeTotalSamples += (pcmBytes.size / 2)
      val audioMs = (activeTotalSamples * 1000L) / sampleRate.coerceAtLeast(1)
      val elapsedMs = (now - activeSynthStartedAtMs).coerceAtLeast(1L)
      val rtf = audioMs.toFloat() / elapsedMs.toFloat()

      scope.launch(audioDispatcher) {
        if (requestId != activeRequestId) return@launch
        if (!activeStreamOpened) {
          audioPlayer.beginStream(sampleRate, activeSpeed)
          activeStreamOpened = true
        }
        audioPlayer.writeStreamChunk(pcmBytes)
      }

      scope.launch(Dispatchers.Main) {
        if (requestId != activeRequestId) return@launch
        pushWaveformSample(rms)
        _metrics.value = SynthesisMetrics(
          ttfaMs = ttfa,
          totalSynthMs = elapsedMs,
          audioDurationMs = audioMs,
          sampleRate = sampleRate,
        )
        _engineStatus.value = EngineStatus.Synthesizing(
          modelName = activeModelSpec?.shortName ?: "Phonon",
          ttfaMs = ttfa,
          generatedAudioMs = audioMs,
          rtf = rtf,
        )
      }
    }

    @JavascriptInterface
    fun onSynthesisComplete(requestId: Long, totalSamples: Long, sampleRate: Int) {
      if (requestId != activeRequestId) return

      val sysReceiver = systemReceiver
      if (sysReceiver != null) {
        sysReceiver.onComplete()
        systemCompletionLatch?.countDown()
        return
      }

      val spec = activeModelSpec
      val elapsedMs = (System.currentTimeMillis() - activeSynthStartedAtMs).coerceAtLeast(1L)
      val ttfa = activeFirstChunkAtMs
      val audioMs = (totalSamples * 1000L) / sampleRate.coerceAtLeast(1)
      val textSnapshot = activeText
      val voiceSnapshot = activeVoiceName

      scope.launch(audioDispatcher) {
        val pcmBytes = audioPlayer.finishStreamAndGetPcm()
        var savedClip: SavedClip? = null
        if (pcmBytes.isNotEmpty() && spec != null) {
          val clipId = UUID.randomUUID().toString().take(8)
          val fileName = "phonon_${System.currentTimeMillis()}_$clipId.wav"
          val outFile = repository.clipFile(fileName)
          WavEncoder.writeWavFile(outFile, pcmBytes, sampleRate)
          savedClip = SavedClip(
            id = clipId,
            text = textSnapshot,
            modelId = spec.id,
            modelName = spec.shortName,
            voiceName = voiceSnapshot,
            fileName = fileName,
            durationMs = audioMs,
            fileSizeBytes = outFile.length(),
            sampleRate = sampleRate,
            createdAtMs = System.currentTimeMillis(),
          )
        }

        scope.launch(Dispatchers.Main) {
          if (savedClip != null) {
            _lastClip.value = savedClip
            onClipSavedListener?.invoke(savedClip)
          }
          _metrics.value = SynthesisMetrics(
            ttfaMs = ttfa,
            totalSynthMs = elapsedMs,
            audioDurationMs = audioMs,
            sampleRate = sampleRate,
          )
          _waveformBars.value = List(WAVEFORM_BAR_COUNT) { 0.08f }
          if (spec != null) {
            _engineStatus.value = EngineStatus.Ready(spec.id, spec.name, sampleRate)
          }
        }
      }
    }

    @JavascriptInterface
    fun onSynthesisCancelled(requestId: Long) {
      val sysReceiver = systemReceiver
      if (sysReceiver != null) {
        sysReceiver.onComplete()
        systemCompletionLatch?.countDown()
        return
      }

      scope.launch(audioDispatcher) {
        audioPlayer.stopAll()
      }
      scope.launch(Dispatchers.Main) {
        _waveformBars.value = List(WAVEFORM_BAR_COUNT) { 0.08f }
        activeModelSpec?.let { spec ->
          _engineStatus.value = EngineStatus.Ready(spec.id, spec.name, _metrics.value.sampleRate)
        }
      }
    }

    @JavascriptInterface
    fun onSynthesisError(requestId: Long, message: String) {
      val sysReceiver = systemReceiver
      if (sysReceiver != null) {
        sysReceiver.onError(message)
        systemCompletionLatch?.countDown()
        return
      }

      scope.launch(audioDispatcher) {
        audioPlayer.stopAll()
      }
      scope.launch(Dispatchers.Main) {
        _waveformBars.value = List(WAVEFORM_BAR_COUNT) { 0.08f }
        _engineStatus.value = EngineStatus.Error(message)
      }
    }
  }

  companion object {
    private const val TAG = "PhononRuntimeEngine"
    private const val LOCAL_HOST = "phonon.local"
    const val WAVEFORM_BAR_COUNT = 34
  }
}
