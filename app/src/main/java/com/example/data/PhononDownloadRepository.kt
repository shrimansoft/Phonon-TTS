package com.example.data

import android.content.Context
import android.os.StatFs
import com.example.data.model.ModelDownloadState
import com.example.data.model.PhononModelSpec
import com.example.data.model.PhononVoiceSpec
import com.example.data.model.VoiceDownloadState
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class GatedModelAccessException(
  val spec: PhononModelSpec,
  message: String,
) : IOException(message)

class PhononDownloadRepository(private val context: Context) {

  val modelsRootDir: File = File(context.filesDir, "phonon_models").apply { mkdirs() }
  val voicesRootDir: File = File(context.filesDir, "phonon_voices").apply { mkdirs() }
  val clipsRootDir: File = File(context.filesDir, "phonon_clips").apply { mkdirs() }
  val runtimeCacheDir: File = File(context.filesDir, "phonon_runtime_cache").apply { mkdirs() }

  private val activeCalls = ConcurrentHashMap<String, Call>()

  val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(25, TimeUnit.SECONDS)
    .readTimeout(120, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()

  fun modelDir(modelId: String): File = File(modelsRootDir, modelId)

  fun voiceFile(voiceId: String): File = File(voicesRootDir, "$voiceId.safetensors")

  fun clipFile(fileName: String): File = File(clipsRootDir, fileName)

  fun isModelDownloaded(spec: PhononModelSpec): Boolean {
    val dir = modelDir(spec.id)
    if (!dir.exists()) return false
    return spec.requiredFiles.all { fileName ->
      val file = File(dir, fileName)
      file.exists() && file.length() > 0L
    }
  }

  fun modelSizeBytes(spec: PhononModelSpec): Long {
    val dir = modelDir(spec.id)
    if (!dir.exists()) return 0L
    return dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
  }

  fun getInitialModelStates(): Map<String, ModelDownloadState> {
    return PhononCatalog.models.associate { spec ->
      val state = if (isModelDownloaded(spec)) {
        ModelDownloadState.Downloaded(modelSizeBytes(spec))
      } else {
        ModelDownloadState.NotDownloaded
      }
      spec.id to state
    }
  }

  fun getVoiceState(voice: PhononVoiceSpec): VoiceDownloadState {
    if (voice.isBuiltInDefault) return VoiceDownloadState.BuiltIn
    val file = voiceFile(voice.id)
    return if (file.exists() && file.length() > 0L) {
      VoiceDownloadState.Downloaded(file.length())
    } else {
      VoiceDownloadState.NotDownloaded
    }
  }

  fun totalStorageUsedBytes(): Long {
    return dirSize(modelsRootDir) + dirSize(voicesRootDir) + dirSize(clipsRootDir)
  }

  fun availableDeviceBytes(): Long {
    return runCatching {
      val stat = StatFs(context.filesDir.absolutePath)
      stat.availableBytes
    }.getOrDefault(0L)
  }

  fun cancelModelDownload(modelId: String) {
    activeCalls.remove(modelId)?.cancel()
  }

  suspend fun downloadModel(
    spec: PhononModelSpec,
    hfToken: String,
    onProgress: (ModelDownloadState.Downloading) -> Unit,
  ): Result<Long> = withContext(Dispatchers.IO) {
    val targetDir = modelDir(spec.id).apply { mkdirs() }
    val estimatedTotalBytes = spec.approxSizeMb.toLong() * 1024L * 1024L
    var cumulativeBytes = 0L

    try {
      for (fileName in spec.requiredFiles) {
        ensureActive()
        val finalFile = File(targetDir, fileName)
        if (finalFile.exists() && finalFile.length() > 0L) {
          cumulativeBytes += finalFile.length()
          onProgress(
            ModelDownloadState.Downloading(
              progress = (cumulativeBytes.toFloat() / estimatedTotalBytes.coerceAtLeast(1L)).coerceIn(0f, 0.99f),
              downloadedBytes = cumulativeBytes,
              totalBytes = estimatedTotalBytes.coerceAtLeast(cumulativeBytes),
              currentFile = fileName,
            ),
          )
          continue
        }

        val url = "https://huggingface.co/${spec.repoId}/resolve/main/$fileName"
        val reqBuilder = Request.Builder()
          .url(url)
          .header("User-Agent", "PhononTTS-Android/1.0")
        if (hfToken.isNotBlank()) {
          reqBuilder.header("Authorization", "Bearer ${hfToken.trim()}")
        }

        val call = httpClient.newCall(reqBuilder.build())
        activeCalls[spec.id] = call

        call.execute().use { response ->
          if (!response.isSuccessful) {
            when (response.code) {
              401, 403 -> if (spec.isGated) {
                throw GatedModelAccessException(
                  spec = spec,
                  message = "Access required for ${spec.name} (CC BY-NC 4.0). Accept the license on huggingface.co/${spec.repoId} and add your Hugging Face read token.",
                )
              } else {
                throw IOException("Access denied (HTTP ${response.code}) while downloading $fileName.")
              }
              404 -> throw IOException("File $fileName was not found in ${spec.repoId}.")
              else -> throw IOException("Download failed (HTTP ${response.code}) for $fileName.")
            }
          }

          val body = response.body ?: throw IOException("Empty response body for $fileName.")
          val fileContentLength = body.contentLength()
          val dynamicTotal = if (fileName == spec.weightFileName && fileContentLength > 0L) {
            cumulativeBytes + fileContentLength
          } else {
            maxOf(estimatedTotalBytes, cumulativeBytes + fileContentLength.coerceAtLeast(0L))
          }

          val partFile = File(targetDir, "$fileName.part")
          body.byteStream().use { input ->
            FileOutputStream(partFile).use { output ->
              val buffer = ByteArray(64 * 1024)
              var read: Int
              var lastEmitMs = 0L
              while (input.read(buffer).also { read = it } != -1) {
                ensureActive()
                output.write(buffer, 0, read)
                cumulativeBytes += read
                val now = System.currentTimeMillis()
                if (now - lastEmitMs >= 90L) {
                  lastEmitMs = now
                  val denom = dynamicTotal.coerceAtLeast(cumulativeBytes.coerceAtLeast(1L))
                  onProgress(
                    ModelDownloadState.Downloading(
                      progress = (cumulativeBytes.toFloat() / denom.toFloat()).coerceIn(0f, 0.99f),
                      downloadedBytes = cumulativeBytes,
                      totalBytes = denom,
                      currentFile = fileName,
                    ),
                  )
                }
              }
              output.flush()
            }
          }

          if (finalFile.exists()) finalFile.delete()
          if (!partFile.renameTo(finalFile)) {
            throw IOException("Could not save $fileName to local storage.")
          }
        }
      }

      activeCalls.remove(spec.id)
      Result.success(modelSizeBytes(spec))
    } catch (e: Exception) {
      activeCalls.remove(spec.id)
      // Clean up any partial files so retries start cleanly
      targetDir.listFiles()?.filter { it.name.endsWith(".part") }?.forEach { it.delete() }
      Result.failure(e)
    }
  }

  suspend fun deleteModel(spec: PhononModelSpec) = withContext(Dispatchers.IO) {
    cancelModelDownload(spec.id)
    modelDir(spec.id).deleteRecursively()
  }

  suspend fun fetchRemoteVoiceCatalog(hfToken: String): Result<List<PhononVoiceSpec>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val url = "https://huggingface.co/${PhononCatalog.VOICES_REPO_ID}/resolve/main/voices.jsonl"
        val reqBuilder = Request.Builder()
          .url(url)
          .header("User-Agent", "PhononTTS-Android/1.0")
        if (hfToken.isNotBlank()) {
          reqBuilder.header("Authorization", "Bearer ${hfToken.trim()}")
        }
        httpClient.newCall(reqBuilder.build()).execute().use { response ->
          if (!response.isSuccessful) {
            throw IOException("Voice catalog unavailable (HTTP ${response.code})")
          }
          val text = response.body?.string().orEmpty()
          val parsed = mutableListOf(PhononCatalog.builtInDefaultVoice)
          val seenIds = mutableSetOf(PhononCatalog.DEFAULT_VOICE_ID)

          text.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("{") }
            .forEach { line ->
              runCatching {
                val obj = JSONObject(line)
                val id = obj.optString("id")
                  .ifBlank { obj.optString("voice_id") }
                  .ifBlank { obj.optString("uid") }
                  .ifBlank { obj.optString("file").substringAfterLast('/').removeSuffix(".safetensors") }
                if (id.isNotBlank() && seenIds.add(id)) {
                  val name = obj.optString("name")
                    .ifBlank { obj.optString("label") }
                    .ifBlank { id }
                  val rawFile = obj.optString("file")
                    .ifBlank { obj.optString("path") }
                    .ifBlank { "voices/$id.safetensors" }
                  val locale = obj.optString("locale")
                    .ifBlank { obj.optString("language", "en-US") }
                  val langCode = locale.substringBefore('-').substringBefore('_').uppercase()
                    .ifBlank { "EN" }
                  val gender = obj.optString("gender", "")
                    .replaceFirstChar { it.uppercase() }
                    .ifBlank { "Studio" }
                  val desc = obj.optString("description")
                    .ifBlank {
                      listOfNotNull(
                        obj.optString("accent").takeIf { it.isNotBlank() },
                        obj.optString("age").takeIf { it.isNotBlank() },
                        obj.optString("style").takeIf { it.isNotBlank() },
                      ).joinToString(" · ").ifBlank { "$locale $gender voice" }
                    }
                  parsed.add(
                    PhononVoiceSpec(
                      id = id,
                      name = name,
                      remotePath = rawFile,
                      language = langCode,
                      locale = locale,
                      gender = gender,
                      description = desc,
                    ),
                  )
                }
              }
            }

          if (parsed.size <= 1) {
            PhononCatalog.curatedCatalogVoices
          } else {
            parsed
          }
        }
      }
    }

  suspend fun downloadVoice(
    voice: PhononVoiceSpec,
    hfToken: String,
  ): Result<Long> = withContext(Dispatchers.IO) {
    if (voice.isBuiltInDefault) return@withContext Result.success(0L)
    runCatching {
      val destFile = voiceFile(voice.id)
      val candidatePaths = listOf(
        voice.remotePath,
        "voices/${voice.id}.safetensors",
        "${voice.id}.safetensors",
      ).filter { it.isNotBlank() }.distinct()

      var lastError: IOException? = null
      for (path in candidatePaths) {
        val url = "https://huggingface.co/${PhononCatalog.VOICES_REPO_ID}/resolve/main/$path"
        val reqBuilder = Request.Builder()
          .url(url)
          .header("User-Agent", "PhononTTS-Android/1.0")
        if (hfToken.isNotBlank()) {
          reqBuilder.header("Authorization", "Bearer ${hfToken.trim()}")
        }
        httpClient.newCall(reqBuilder.build()).execute().use { response ->
          if (response.isSuccessful) {
            val bytes = response.body?.bytes() ?: throw IOException("Empty voice file")
            val partFile = File(voicesRootDir, "${voice.id}.safetensors.part")
            partFile.writeBytes(bytes)
            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
              throw IOException("Could not save voice file.")
            }
            return@runCatching destFile.length()
          } else {
            lastError = IOException("Could not download voice (HTTP ${response.code})")
          }
        }
      }
      throw lastError ?: IOException("Voice file not found on Hugging Face.")
    }
  }

  suspend fun deleteVoice(voiceId: String) = withContext(Dispatchers.IO) {
    voiceFile(voiceId).delete()
  }

  private fun dirSize(dir: File): Long {
    if (!dir.exists()) return 0L
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
  }
}
