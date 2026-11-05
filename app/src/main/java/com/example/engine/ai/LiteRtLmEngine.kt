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
import java.io.FileNotFoundException

/**
 * High-performance on-device LLM engine powered by Google AI Edge LiteRT-LM.
 * Executes Gemma 3 1B INT4 (.litertlm) models locally with zero cloud network calls.
 */
class LiteRtLmEngine(private val context: Context) : AutoCloseable {

    companion object {
        private const val TAG = "LiteRtLmEngine"
        const val DEFAULT_MODEL_NAME = "gemma3-1b-it-int4.litertlm"
        const val MODELS_DIR_NAME = "models"
        const val MIN_MODEL_SIZE_BYTES = 10 * 1024 * 1024L // Minimum 10 MB for valid weights file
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
    var activeModelFile: File? = null
        private set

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
     * Checks if a compatible model file exists in private storage.
     */
    fun findExistingModelFile(): File? {
        val dir = getModelsDirectory()
        // Check default name first
        val defaultFile = File(dir, DEFAULT_MODEL_NAME)
        if (defaultFile.exists() && defaultFile.length() > MIN_MODEL_SIZE_BYTES) {
            return defaultFile
        }
        // Check any .litertlm file with adequate size
        val files = dir.listFiles { _, name -> name.endsWith(".litertlm", ignoreCase = true) }
        return files?.filter { it.length() > MIN_MODEL_SIZE_BYTES }?.maxByOrNull { it.lastModified() }
    }

    /**
     * Validates that model file is not missing, empty, or corrupt.
     */
    fun validateModelFile(file: File): Result<Unit> {
        if (!file.exists()) {
            return Result.failure(FileNotFoundException("Model file not found in private storage: ${file.name}"))
        }
        if (!file.name.endsWith(".litertlm", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Unsupported model file extension: ${file.name}. Expected .litertlm format."))
        }
        if (file.length() < MIN_MODEL_SIZE_BYTES) {
            return Result.failure(IllegalStateException("Model file is too small (${file.length() / 1024} KB) or truncated. Gemma 3 1B INT4 model is expected to be ~0.8–1.2 GB."))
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
     * Prevents duplicate/concurrent initializations with a Mutex.
     */
    suspend fun initialize(modelFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        initMutex.withLock {
            // Check if already initialized with this exact model
            if (currentState == State.READY && engine != null && activeModelFile?.absolutePath == modelFile.absolutePath) {
                Log.d(TAG, "Gemma 3 engine is already active and ready with ${modelFile.name}. Skipping redundant initialization.")
                return@withLock Result.success(Unit)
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
            activeModelFile = modelFile

            try {
                // Safely close existing engine instance before initializing new weights
                closeInternal()

                Log.d(TAG, "Initializing LiteRT-LM runtime for model: ${modelFile.absolutePath} (${modelFile.length() / (1024 * 1024)} MB)")

                // Prefer CPU backend for maximum stability across all Android devices, with fallback
                val config = try {
                    EngineConfig(
                        modelPath = modelFile.absolutePath,
                        backend = Backend.CPU()
                    )
                } catch (e: Throwable) {
                    Log.w(TAG, "EngineConfig with CPU backend failed: ${e.message}, falling back to default config")
                    EngineConfig(modelPath = modelFile.absolutePath)
                }

                val newEngine = Engine(config)
                newEngine.initialize()

                engine = newEngine
                currentState = State.READY
                Log.i(TAG, "LiteRT-LM Gemma 3 1B model loaded successfully into memory.")
                Result.success(Unit)
            } catch (e: Throwable) {
                val errMsg = e.localizedMessage ?: e.javaClass.simpleName
                Log.e(TAG, "LiteRT-LM engine initialization failed: $errMsg", e)
                currentState = State.ERROR
                lastError = errMsg
                closeInternal()
                Result.failure(e)
            }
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

        try {
            val conversation = currentEngine.createConversation()
            try {
                val response = conversation.sendMessage(prompt)
                response.toString().trim()
            } finally {
                try {
                    conversation.close()
                } catch (ignored: Throwable) {}
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Inference error: ${e.message}", e)
            throw e
        }
    }

    private fun closeInternal() {
        try {
            engine?.close()
        } catch (e: Throwable) {
            Log.w(TAG, "Error closing engine: ${e.message}")
        } finally {
            engine = null
        }
    }

    override fun close() {
        closeInternal()
        currentState = State.UNINITIALIZED
    }
}
