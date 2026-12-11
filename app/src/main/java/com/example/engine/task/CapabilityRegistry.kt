package com.example.engine.task

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

enum class CapabilityCategory {
    SYSTEM,
    APPS,
    ACCESSIBILITY,
    NOTIFICATIONS,
    TELECOM,
    MEDIA,
    CONTACTS,
    CALENDAR,
    FILES,
    CAMERA,
    LOCATION_NAV,
    BROWSER_SEARCH,
    ALARMS_REMINDERS,
    MESSAGING,
    MEMORY_NOTES
}

enum class CapabilityAvailability {
    AVAILABLE,
    NEEDS_PERMISSION,
    NEEDS_SPECIAL_ACCESS,
    UNSUPPORTED_OS_VERSION,
    UNAVAILABLE_ON_DEVICE
}

enum class VerificationMode {
    OS_STATE_QUERY,      // Independent query via SystemService / ContentResolver
    CALLBACK_OBSERVATION,// Telecom / MediaController state check
    INTENT_HANDOFF_ONLY, // Android delegates final confirmation to target app UI
    LOCAL_DB_READBACK    // Verified by reading back from encrypted Room DB
}

/**
 * Execution contract implemented by independent domain adapters.
 */
interface ExecutionAdapter {
    val adapterName: String

    suspend fun execute(
        capabilityId: String,
        params: Map<String, String>,
        context: TaskExecutionContext
    ): AdapterExecutionOutput

    suspend fun verify(
        capabilityId: String,
        params: Map<String, String>,
        output: AdapterExecutionOutput,
        context: TaskExecutionContext
    ): VerificationOutcome
}

/**
 * Metadata-rich descriptor registered inside [CapabilityRegistry].
 */
data class CapabilityDescriptor(
    val id: String,
    val category: CapabilityCategory,
    val description: String,
    val parameterSchema: Map<String, String> = emptyMap(),
    val requiredPermissions: List<String> = emptyList(),
    val requiresSpecialAccess: String? = null,
    val minSdk: Int = Build.VERSION_CODES.N,
    val maxSdk: Int = Int.MAX_VALUE,
    val riskLevel: TaskRiskLevel,
    val isDestructive: Boolean = false,
    val isExternallyVisibleSideEffect: Boolean = false,
    val verificationMode: VerificationMode = VerificationMode.OS_STATE_QUERY,
    val fallbackCapabilityId: String? = null,
    val adapter: ExecutionAdapter,
    val deviceAvailabilityProbe: (Context) -> CapabilityAvailability = { ctx ->
        defaultAvailabilityCheck(ctx, minSdk, maxSdk, requiredPermissions)
    }
) {
    fun evaluateAvailability(context: Context): CapabilityAvailability = deviceAvailabilityProbe(context)

    companion object {
        fun defaultAvailabilityCheck(
            context: Context,
            minSdk: Int,
            maxSdk: Int,
            requiredPermissions: List<String>
        ): CapabilityAvailability {
            if (Build.VERSION.SDK_INT < minSdk || Build.VERSION.SDK_INT > maxSdk) {
                return CapabilityAvailability.UNSUPPORTED_OS_VERSION
            }
            val missing = requiredPermissions.any { perm ->
                ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
            }
            return if (missing) CapabilityAvailability.NEEDS_PERMISSION else CapabilityAvailability.AVAILABLE
        }
    }
}

/**
 * Dynamic registry of all phone capabilities discovered at runtime.
 * Planners query this registry instead of assuming any device supports every action.
 */
class CapabilityRegistry {

    private val descriptors = linkedMapOf<String, CapabilityDescriptor>()

    fun register(descriptor: CapabilityDescriptor) {
        descriptors[descriptor.id] = descriptor
    }

    fun registerAll(items: List<CapabilityDescriptor>) {
        items.forEach { register(it) }
    }

    fun get(capabilityId: String): CapabilityDescriptor? = descriptors[capabilityId]

    fun getAll(): List<CapabilityDescriptor> = descriptors.values.toList()

    fun getByCategory(category: CapabilityCategory): List<CapabilityDescriptor> =
        descriptors.values.filter { it.category == category }

    fun snapshotForContext(context: Context): List<Pair<CapabilityDescriptor, CapabilityAvailability>> =
        descriptors.values.map { it to it.evaluateAvailability(context) }

    fun buildPlannerManifest(context: Context): String {
        return buildString {
            snapshotForContext(context).forEach { (desc, availability) ->
                val params = if (desc.parameterSchema.isEmpty()) {
                    "{}"
                } else {
                    desc.parameterSchema.entries.joinToString(", ", "{", "}") { "${it.key}:${it.value}" }
                }
                append("- ${desc.id} [${availability.name} | risk=${desc.riskLevel.name}]: ${desc.description} | args=$params\n")
            }
        }
    }
}
