package com.example.engine.ai

import android.content.Context
import android.os.StatFs
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.security.MessageDigest

/**
 * High-performance on-device LLM engine powered by Google AI Edge LiteRT-LM 0.18.0.
 * Executes Gemma 3 1B INT4 (.litertlm) models locally with zero cloud network calls.
 * Optimized for Android devices including MediaTek Dimensity 6300 (OPPO K12x 5G).
 */
class LiteRtLmEngine(private val context: Context) : AutoCloseable {

    companion object {
        private const val TAG = "LiteRtLmEngine"
        const val DEFAULT_MODEL_NAME = "gemma3-1b-it-int4.litertlm"
        const val MODELS_DIR_NAME = "models"
        const val CACHE_DIR_NAME = "litertlm"
        const val MIN_MODEL_SIZE_BYTES = 50 * 1024 * 1024L // Minimum 50 MB threshold (557 MB expected for Gemma 3 1B INT4)
        const val TEST_INFERENCE_PROMPT = "Reply with NEXOR READY."

        /**
         * Calculates SHA-256 hash of a model file for diagnostic validation.
         */
        fun calculateSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(1024 * 1024)
                var bytesRead: Int
                while (fis.read(buffer).also { bytesRead = it } != -1) {
                    digest.update(buffer, 0, bytesRead)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }

    enum class State {
        UNINITIALIZED,
        INITIALIZING,
        READY,
        ERROR
    }

    private val initMutex = Mutex()

    @Volatile
    private var engine: Engine? = null

    @Volatile
    var currentState: State = State.UNINITIALIZED
        private set

    @Volatile
    var lastError: String? = null
        private set

    @Volatile
    var lastRawError: String? = null
        private set

    @Volatile
    var lastModelInfoSummary: String? = null
        private set

    @Volatile
    var lastDiagnosticTrace: String? = null
        private set

    @Volatile
    var activeModelFile: File? = null
        private set

    @Volatile
    var lastVerifiedSha256: String? = null
        private set

    @Volatile
    var lastInferenceLatencyMs: Long = 0L
        private set

    fun getModelSizeBytes(): Long = activeModelFile?.length() ?: 0L

    /**
     * Directory inside private app storage dedicated to LiteRT-LM model files.
     */
    fun getModelsDirectory(): File {
        val dir = File(context.filesDir, MODELS_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    /**
     * Dedicated writable cache directory for LiteRT-LM FlatBuffer memory-mapping & scratchpads.
     */
    fun getCacheDirectory(): File {
        val dir = File(context.cacheDir, CACHE_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    /**
     * Checks if a compatible model file exists in private storage.
     * Prioritizes the user's preferred path (stored in settings), then scans models directory.
     * Excludes temporary (.tmp) and backup (.bak) files to prevent loading outdated or corrupt copies.
     */
    fun findExistingModelFile(preferredPath: String? = null): File? {
        if (!preferredPath.isNullOrBlank()) {
            val preferredFile = File(preferredPath)
            if (preferredFile.exists() && preferredFile.isFile && preferredFile.length() > MIN_MODEL_SIZE_BYTES && preferredFile.name.endsWith(".litertlm", ignoreCase = true)) {
                return preferredFile
            }
        }
        val dir = getModelsDirectory()
        // Clean directory scan excluding .tmp and .bak
        val files = dir.listFiles { _, name ->
            name.endsWith(".litertlm", ignoreCase = true) && !name.endsWith(".tmp", ignoreCase = true) && !name.endsWith(".bak", ignoreCase = true)
        } ?: emptyArray()

        // Check default name first
        val defaultFile = File(dir, DEFAULT_MODEL_NAME)
        if (defaultFile.exists() && defaultFile.length() > MIN_MODEL_SIZE_BYTES) {
            return defaultFile
        }

        return files.filter { it.length() > MIN_MODEL_SIZE_BYTES }.maxByOrNull { it.lastModified() }
    }

    /**
     * Validates that model file is not missing, empty, truncated, or unreadable.
     */
    fun validateModelFile(file: File): Result<Unit> {
        if (!file.exists()) {
            return Result.failure(FileNotFoundException("Model file missing from private storage: ${file.absolutePath}"))
        }
        if (!file.isFile) {
            return Result.failure(IllegalArgumentException("Model path is not a regular file: ${file.absolutePath}"))
        }
        if (!file.canRead()) {
            return Result.failure(SecurityException("Model file is unreadable (permission denied): ${file.name}"))
        }
        if (!file.name.endsWith(".litertlm", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Invalid model format: ${file.name}. Expected .litertlm file."))
        }
        val fileLength = file.length()
        if (fileLength < MIN_MODEL_SIZE_BYTES) {
            val lengthMb = fileLength / (1024 * 1024)
            return Result.failure(IllegalStateException("Model file is incomplete or truncated (${lengthMb} MB). Gemma 3 1B INT4 is expected to be ~557 MB (584,417,280 bytes). Please re-import the file."))
        }

        // Validate that first 16 bytes are readable and not all zeros (FlatBuffers integrity check)
        try {
            FileInputStream(file).use { fis ->
                val header = ByteArray(16)
                val read = fis.read(header)
                if (read < 16 || header.all { it == 0.toByte() }) {
                    return Result.failure(IllegalStateException("Model file header verification failed. The file appears corrupted or empty."))
                }
            }
        } catch (e: Exception) {
            return Result.failure(IllegalStateException("Could not read model file header: ${e.localizedMessage}"))
        }

        return Result.success(Unit)
    }

    /**
     * Checks available storage space before copying a model file.
     */
    fun checkStorageAvailable(requiredBytes: Long): Result<Unit> {
        return try {
            val stat = StatFs(context.filesDir.path)
            val availableBytes = stat.availableBytes
            if (availableBytes < requiredBytes) {
                val availMb = availableBytes / (1024 * 1024)
                val reqMb = requiredBytes / (1024 * 1024)
                Result.failure(IllegalStateException("Insufficient device storage. Available: ${availMb} MB, Required: ${reqMb} MB."))
            } else {
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.success(Unit)
        }
    }

    /**
     * Asynchronously initializes the LiteRT-LM Engine on Dispatchers.IO.
     * Uses Mutex to prevent duplicate initializations.
     * Explicitly provides writable cacheDir to prevent buffer mapping failures on MediaTek Dimensity 6300.
     */
    suspend fun initialize(modelFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        initMutex.withLock {
            // Check if already initialized with this exact model
            if (currentState == State.READY && engine != null && activeModelFile?.canonicalPath == modelFile.canonicalPath) {
                Log.d(TAG, "Gemma 3 engine is already active and ready with ${modelFile.name}. Skipping redundant initialization.")
                return@withLock Result.success(Unit)
            }

            // Ensure read permissions
            try {
                modelFile.setReadable(true, false)
            } catch (e: Exception) {
                Log.w(TAG, "Could not set readable flag on model file: ${e.message}")
            }

            val validation = validateModelFile(modelFile)
            if (validation.isFailure) {
                val err = validation.exceptionOrNull()?.localizedMessage ?: "Model validation error"
                Log.w(TAG, "Model validation failed: $err")
                currentState = State.ERROR
                lastError = err
                return@withLock Result.failure(validation.exceptionOrNull() ?: IllegalStateException(err))
            }

            currentState = State.INITIALIZING
            lastError = null
            lastRawError = null
            lastDiagnosticTrace = null
            activeModelFile = modelFile

            try {
                // Compute SHA-256 for diagnostics in background
                try {
                    val sha = calculateSha256(modelFile)
                    lastVerifiedSha256 = sha
                    Log.i(TAG, "Model destination verified: ${modelFile.name} (${modelFile.length()} bytes), SHA-256: ${sha.take(16)}...")
                } catch (e: Exception) {
                    Log.w(TAG, "Non-fatal: could not compute SHA-256 for ${modelFile.name}: ${e.message}")
                }

                // Safely close previous engine instance before initializing new weights
                closeInternal()

                val canonicalPath = modelFile.canonicalPath
                val cacheDir = getCacheDirectory().canonicalPath

                Log.d(TAG, "Validating LiteRT-LM ModelInfo container metadata at $canonicalPath")
                try {
                    com.google.ai.edge.litertlm.ModelInfo.from(canonicalPath).use { info ->
                        val minRuntime = info.minRuntimeVersion()
                        val maxTokens = info.maxContextTokens()
                        val backends = try { info.supportedBackends(com.google.ai.edge.litertlm.Modality.TEXT) } catch (_: Throwable) { emptyList() }
                        val summary = "Type: ${info.modelType}, MinRuntime: $minRuntime, MaxContextTokens: $maxTokens, Backends: $backends"
                        lastModelInfoSummary = summary
                        Log.i(TAG, "ModelInfo validation passed: $summary")
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "ModelInfo inspection warning: ${e.message}")
                    lastModelInfoSummary = "Inspection warning: ${e.message}"
                }

                Log.d(TAG, "Configuring LiteRT-LM runtime: modelPath=$canonicalPath, cacheDir=$cacheDir, backend=Backend.CPU()")

                // Configure engine with CPU backend, explicit cacheDir, and 1024 maxNumTokens for memory stability
                val config = try {
                    EngineConfig(
                        modelPath = canonicalPath,
                        backend = Backend.CPU(),
                        maxNumTokens = 1024,
                        cacheDir = cacheDir
                    )
                } catch (e: Throwable) {
                    Log.w(TAG, "EngineConfig with full parameters failed: ${e.message}, trying minimal CPU config")
                    try {
                        EngineConfig(
                            modelPath = canonicalPath,
                            backend = Backend.CPU()
                        )
                    } catch (e2: Throwable) {
                        Log.w(TAG, "EngineConfig with CPU backend failed: ${e2.message}, using default config")
                        EngineConfig(modelPath = canonicalPath)
                    }
                }

                val newEngine = Engine(config)
                newEngine.initialize()

                // Only assign after initialize() completes successfully
                engine = newEngine
                currentState = State.READY
                Log.i(TAG, "LiteRT-LM Gemma 3 1B INT4 model loaded successfully on CPU. Engine is READY.")
                Result.success(Unit)
            } catch (e: Throwable) {
                val diagnostic = formatDetailedError(e, modelFile, modelFile.canonicalPath)
                Log.e(TAG, "LiteRT-LM initialization failed: $diagnostic", e)
                currentState = State.ERROR
                lastError = diagnostic
                Result.failure(IllegalStateException(diagnostic, e))
            }
        }
    }

    private fun formatDetailedError(e: Throwable, modelFile: File, canonicalPath: String): String {
        val rawMsg = e.localizedMessage ?: e.message ?: e.javaClass.simpleName
        lastRawError = "$rawMsg (${e.javaClass.name})"
        lastDiagnosticTrace = Log.getStackTraceString(e)

        return when {
            rawMsg.contains("FlatBuffer verification failed", ignoreCase = true) || rawMsg.contains("not a valid Flatbuffer buffer", ignoreCase = true) || rawMsg.contains("Failed to load model from buffer", ignoreCase = true) -> {
                val sizeBytes = modelFile.length()
                val sizeMb = String.format(java.util.Locale.US, "%.1f", sizeBytes / (1024.0 * 1024.0))
                val sha = lastVerifiedSha256 ?: "computing..."
                "Failed to load model from buffer – FlatBuffer verification failed.\n" +
                "File: ${modelFile.name} ($sizeBytes bytes / $sizeMb MB)\n" +
                "Path: $canonicalPath\n" +
                "SHA-256: $sha\n" +
                "Details: The binary FlatBuffer structure or LlmMetadata within this file could not be parsed by LiteRT-LM 0.18.0. " +
                "Ensure the download from litert-community/Gemma3-1B-IT (expected: 584,417,280 bytes) finished completely.\n" +
                "Native: $rawMsg"
            }
            rawMsg.contains("memory", ignoreCase = true) || rawMsg.contains("OOM", ignoreCase = true) || e is OutOfMemoryError ->
                "Insufficient device memory: Native buffer allocation failed for model weights in RAM.\nNative: $rawMsg"
            rawMsg.contains("backend", ignoreCase = true) ->
                "Native backend error: Backend.CPU() failed on ${android.os.Build.SUPPORTED_ABIS.joinToString()}.\nNative: $rawMsg"
            rawMsg.contains("not found", ignoreCase = true) || rawMsg.contains("file", ignoreCase = true) ->
                "Model file not found or inaccessible at $canonicalPath.\nNative: $rawMsg"
            else ->
                "Failed to create engine: $rawMsg"
        }
    }

    /**
     * Generates a local response without any cloud fallback.
     */
    suspend fun generateResponse(prompt: String): String = withContext(Dispatchers.IO) {
        val currentEngine = engine
        if (currentEngine == null || currentState != State.READY) {
            val err = lastError ?: "LiteRT-LM engine is not initialized. Please import and initialize Gemma 3 in Settings."
            throw IllegalStateException(err)
        }

        val startTime = System.currentTimeMillis()
        try {
            val conversation = currentEngine.createConversation()
            try {
                val response = conversation.sendMessage(prompt)
                val text = response.toString().trim()
                lastInferenceLatencyMs = System.currentTimeMillis() - startTime
                text
            } finally {
                try {
                    conversation.close()
                } catch (ignored: Throwable) {}
            }
        } catch (e: Throwable) {
            lastInferenceLatencyMs = System.currentTimeMillis() - startTime
            Log.e(TAG, "Inference error: ${e.message}", e)
            throw e
        }
    }

    private fun closeInternal() {
        try {
            val existing = engine
            if (existing != null) {
                existing.close()
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error closing previous engine instance: ${e.message}")
        } finally {
            engine = null
        }
    }

    override fun close() {
        closeInternal()
        currentState = State.UNINITIALIZED
    }
}
