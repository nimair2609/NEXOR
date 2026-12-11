package com.example.engine.adapter

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.example.engine.control.PhoneControlEngine
import com.example.engine.task.AdapterExecutionOutput
import com.example.engine.task.ExecutionAdapter
import com.example.engine.task.TaskExecutionContext
import com.example.engine.task.TaskVerificationStatus
import com.example.engine.task.VerificationOutcome
import com.example.telecom.CallAudioRoute
import com.example.telecom.CallManager
import com.example.telecom.NexorCallState
import org.json.JSONArray
import org.json.JSONObject

class TelecomContactsAdapter(
    private val context: Context,
    private val phoneControl: PhoneControlEngine,
    private val callManager: CallManager? = null
) : ExecutionAdapter {

    override val adapterName: String = "TelecomContactsAdapter"

    override suspend fun execute(
        capabilityId: String,
        params: Map<String, String>,
        context: TaskExecutionContext
    ): AdapterExecutionOutput {
        return when (capabilityId) {
            "contacts.find" -> executeFindContact(params)
            "contacts.create" -> executeCreateContact(params)
            "contacts.toggle_favourite" -> executeToggleFavourite(params)
            "telecom.place_call" -> executePlaceCall(params)
            "telecom.dial_number" -> executeDialNumber(params)
            "telecom.answer_call" -> executeAnswerCall()
            "telecom.end_call" -> executeEndCall()
            "telecom.mute" -> executeMuteCall(params)
            "telecom.speaker" -> executeSpeakerRoute(params)
            "telecom.hold" -> executeHoldCall()
            else -> AdapterExecutionOutput(
                dispatched = false,
                message = "Unsupported telecom/contacts capability: $capabilityId"
            )
        }
    }

    override suspend fun verify(
        capabilityId: String,
        params: Map<String, String>,
        output: AdapterExecutionOutput,
        context: TaskExecutionContext
    ): VerificationOutcome {
        if (!output.dispatched) {
            return VerificationOutcome(
                status = when {
                    output.missingPermission != null -> TaskVerificationStatus.BLOCKED_PERMISSION
                    output.policyBlockedReason != null -> TaskVerificationStatus.BLOCKED_POLICY
                    else -> TaskVerificationStatus.VERIFIED_FAILED
                },
                evidence = output.message
            )
        }

        return when (capabilityId) {
            "telecom.place_call" -> {
                if (output.isManualHandoff) {
                    VerificationOutcome(
                        status = TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF,
                        evidence = "Opened dialer screen; call not placed automatically."
                    )
                } else {
                    val activeTelecom = callManager?.uiState?.value?.calls?.any {
                        it.state == NexorCallState.DIALING ||
                            it.state == NexorCallState.CONNECTING ||
                            it.state == NexorCallState.ACTIVE
                    } == true
                    if (activeTelecom) {
                        VerificationOutcome(
                            status = TaskVerificationStatus.VERIFIED_SUCCESS,
                            evidence = "Telecom InCallService confirmed active/dialing call session."
                        )
                    } else {
                        VerificationOutcome(
                            status = TaskVerificationStatus.UNVERIFIED,
                            evidence = "Call intent handed to Telecom stack; cellular connection not yet confirmed active."
                        )
                    }
                }
            }

            "telecom.dial_number" -> VerificationOutcome(
                status = TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF,
                evidence = "System dialer opened with number prefilled."
            )

            "telecom.answer_call" -> {
                val calls = callManager?.uiState?.value?.calls.orEmpty()
                val answeredOrActive = calls.any { it.state == NexorCallState.ACTIVE } ||
                    calls.none { it.state == NexorCallState.RINGING }
                VerificationOutcome(
                    status = if (answeredOrActive) TaskVerificationStatus.VERIFIED_SUCCESS else TaskVerificationStatus.UNVERIFIED,
                    evidence = if (answeredOrActive) "Call transitioned out of RINGING." else "Answer signal sent to Telecom."
                )
            }

            "telecom.end_call" -> {
                val hasActive = callManager?.uiState?.value?.calls?.any {
                    it.state != NexorCallState.DISCONNECTED && it.state != NexorCallState.IDLE
                } == true
                VerificationOutcome(
                    status = if (!hasActive) TaskVerificationStatus.VERIFIED_SUCCESS else TaskVerificationStatus.UNVERIFIED,
                    evidence = if (!hasActive) "No active Telecom call remains." else "Disconnect signal issued."
                )
            }

            "telecom.mute" -> {
                val wantMuted = params["muted"]?.toBooleanStrictOrNull() ?: true
                val actualMuted = callManager?.uiState?.value?.isMuted == wantMuted
                VerificationOutcome(
                    status = if (actualMuted) TaskVerificationStatus.VERIFIED_SUCCESS else TaskVerificationStatus.VERIFIED_FAILED,
                    evidence = "CallManager.isMuted=${callManager?.uiState?.value?.isMuted}"
                )
            }

            "telecom.speaker" -> {
                val wantSpeaker = params["enabled"]?.toBooleanStrictOrNull() ?: true
                val expectedRoute = if (wantSpeaker) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE
                val matched = callManager?.uiState?.value?.currentAudioRoute == expectedRoute
                VerificationOutcome(
                    status = if (matched) TaskVerificationStatus.VERIFIED_SUCCESS else TaskVerificationStatus.UNVERIFIED,
                    evidence = "Audio route=${callManager?.uiState?.value?.currentAudioRoute}"
                )
            }

            "contacts.create" -> {
                val name = params["name"]?.trim().orEmpty()
                val match = if (name.isNotBlank()) phoneControl.findContactCandidates(name, 1).firstOrNull() else null
                if (match != null) {
                    VerificationOutcome(
                        status = TaskVerificationStatus.VERIFIED_SUCCESS,
                        evidence = "Re-queried ContactsContract and found ${match.displayName}."
                    )
                } else {
                    VerificationOutcome(
                        status = TaskVerificationStatus.UNVERIFIED,
                        evidence = "Insert committed to ContactsContract; sync pending."
                    )
                }
            }

            else -> VerificationOutcome(
                status = TaskVerificationStatus.VERIFIED_SUCCESS,
                evidence = output.message
            )
        }
    }

    private fun executeFindContact(params: Map<String, String>): AdapterExecutionOutput {
        if (!phoneControl.hasContactsPermission()) {
            return AdapterExecutionOutput(
                dispatched = false,
                message = "Contacts permission is required to search contacts, Boss.",
                missingPermission = Manifest.permission.READ_CONTACTS
            )
        }
        val query = (params["query"] ?: params["contact"] ?: params["name"]).orEmpty().trim()
        if (query.isBlank()) {
            return AdapterExecutionOutput(
                dispatched = false,
                message = "Please specify which contact name you want me to look up, Boss."
            )
        }

        val candidates = phoneControl.findContactCandidates(query, limit = 5)
        if (candidates.isEmpty()) {
            return AdapterExecutionOutput(
                dispatched = false,
                message = "I couldn't find any contact matching \"$query\" in your address book, Boss."
            )
        }

        val primary = candidates.first()
        val arr = JSONArray().apply {
            candidates.forEach { c ->
                put(JSONObject().apply {
                    put("displayName", c.displayName)
                    put("phoneNumber", c.phoneNumber)
                })
            }
        }
        val readable = candidates.joinToString("; ") { "${it.displayName}: ${it.phoneNumber}" }
        return AdapterExecutionOutput(
            dispatched = true,
            message = if (candidates.size == 1) {
                "Found ${primary.displayName}: ${primary.phoneNumber}."
            } else {
                "Found ${candidates.size} matching contacts: $readable."
            },
            outputData = mapOf(
                "displayName" to primary.displayName,
                "phoneNumber" to primary.phoneNumber,
                "candidateCount" to candidates.size.toString(),
                "candidatesJson" to arr.toString()
            ),
            alreadyVerifiedStatus = TaskVerificationStatus.VERIFIED_SUCCESS
        )
    }

    private fun executeCreateContact(params: Map<String, String>): AdapterExecutionOutput {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return AdapterExecutionOutput(
                dispatched = false,
                message = "Write Contacts permission is needed before creating a contact, Boss.",
                missingPermission = Manifest.permission.WRITE_CONTACTS
            )
        }

        val name = params["name"]?.trim().orEmpty()
        val phone = (params["phone"] ?: params["phoneNumber"] ?: params["number"]).orEmpty().trim()
        if (name.isBlank() || phone.isBlank()) {
            return AdapterExecutionOutput(
                dispatched = false,
                message = "Both a contact name and phone number are required to save a contact."
            )
        }

        return try {
            val ops = ArrayList<ContentProviderOperation>().apply {
                add(
                    ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                        .build()
                )
                add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                        .build()
                )
                add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                        .withValue(
                            ContactsContract.CommonDataKinds.Phone.TYPE,
                            ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                        )
                        .build()
                )
            }
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            AdapterExecutionOutput(
                dispatched = true,
                message = "Saved new contact $name ($phone), Boss.",
                outputData = mapOf("displayName" to name, "phoneNumber" to phone)
            )
        } catch (e: Exception) {
            AdapterExecutionOutput(
                dispatched = false,
                message = "Failed to save contact $name: ${e.localizedMessage ?: "unknown error"}"
            )
        }
    }

    @SuppressLint("Range")
    private fun executeToggleFavourite(params: Map<String, String>): AdapterExecutionOutput {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return AdapterExecutionOutput(
                dispatched = false,
                message = "Write Contacts permission is needed to update favourites, Boss.",
                missingPermission = Manifest.permission.WRITE_CONTACTS
            )
        }
        val query = (params["contact"] ?: params["name"] ?: params["contactId"]).orEmpty().trim()
        val starred = params["starred"]?.toBooleanStrictOrNull() ?: true
        if (query.isBlank()) {
            return AdapterExecutionOutput(dispatched = false, message = "Contact name or ID required.")
        }

        return try {
            val lookupUri = ContactsContract.Contacts.CONTENT_URI
            var contactId: String? = null
            var displayName: String = query
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME),
                "${ContactsContract.Contacts.DISPLAY_NAME} LIKE ? OR ${ContactsContract.Contacts._ID} = ?",
                arrayOf("%$query%", query),
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    contactId = c.getString(c.getColumnIndex(ContactsContract.Contacts._ID))
                    displayName = c.getString(c.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)) ?: query
                }
            }
            val resolvedId = contactId ?: return AdapterExecutionOutput(
                dispatched = false,
                message = "Could not find contact \"$query\"."
            )
            val values = ContentValues().apply {
                put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
            }
            val updated = context.contentResolver.update(
                ContactsContract.Contacts.CONTENT_URI,
                values,
                "${ContactsContract.Contacts._ID} = ?",
                arrayOf(resolvedId)
            )
            AdapterExecutionOutput(
                dispatched = updated > 0,
                message = if (updated > 0) {
                    if (starred) "Added $displayName to Favourites, Boss." else "Removed $displayName from Favourites, Boss."
                } else {
                    "Could not update favourite status for $displayName."
                },
                outputData = mapOf("contactId" to resolvedId, "displayName" to displayName, "starred" to starred.toString())
            )
        } catch (e: Exception) {
            AdapterExecutionOutput(
                dispatched = false,
                message = "Favourite update failed: ${e.localizedMessage ?: "error"}"
            )
        }
    }

    private fun executePlaceCall(params: Map<String, String>): AdapterExecutionOutput {
        val rawTarget = (params["phoneNumber"] ?: params["phone"] ?: params["contact"]).orEmpty().trim()
        if (rawTarget.isBlank()) {
            return AdapterExecutionOutput(dispatched = false, message = "Recipient or phone number is required.")
        }

        val (number, resolvedName) = if (rawTarget.any { it.isDigit() }) {
            rawTarget to (params["contact"]?.takeIf { it.isNotBlank() } ?: rawTarget)
        } else {
            val found = phoneControl.findContactPhoneNumber(rawTarget)
            found.first.orEmpty() to found.second
        }

        if (number.isBlank()) {
            return AdapterExecutionOutput(
                dispatched = false,
                message = "I couldn't find a phone number for $rawTarget in your contacts, Boss."
            )
        }

        val hasCallPhone = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasCallPhone) {
            return try {
                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(dialIntent)
                AdapterExecutionOutput(
                    dispatched = true,
                    isManualHandoff = true,
                    message = "CALL_PHONE permission isn't granted, so I opened the dialer with $resolvedName ($number) ready for you to tap Call, Boss.",
                    outputData = mapOf("displayName" to resolvedName, "phoneNumber" to number)
                )
            } catch (e: Exception) {
                AdapterExecutionOutput(
                    dispatched = false,
                    message = "Could not open phone dialer: ${e.localizedMessage ?: "error"}",
                    missingPermission = Manifest.permission.CALL_PHONE
                )
            }
        }

        if (callManager != null) {
            val (ok, msg) = callManager.placeOutgoingCall(number)
            return AdapterExecutionOutput(
                dispatched = ok,
                message = if (ok) "Calling $resolvedName ($number), Boss." else msg,
                outputData = mapOf("displayName" to resolvedName, "phoneNumber" to number)
            )
        }

        val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        return try {
            if (telecom != null) {
                telecom.placeCall(Uri.fromParts("tel", number, null), android.os.Bundle())
            } else {
                val intent = Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
            AdapterExecutionOutput(
                dispatched = true,
                message = "Calling $resolvedName ($number), Boss.",
                outputData = mapOf("displayName" to resolvedName, "phoneNumber" to number)
            )
        } catch (se: SecurityException) {
            AdapterExecutionOutput(
                dispatched = false,
                message = "Phone call permission is required: ${se.localizedMessage}",
                missingPermission = Manifest.permission.CALL_PHONE
            )
        } catch (e: Exception) {
            AdapterExecutionOutput(
                dispatched = false,
                message = "Failed to initiate call to $resolvedName: ${e.localizedMessage ?: "error"}"
            )
        }
    }

    private fun executeDialNumber(params: Map<String, String>): AdapterExecutionOutput {
        val target = (params["phoneNumber"] ?: params["contact"]).orEmpty().trim()
        val (ok, msg) = phoneControl.dialNumber(target)
        return AdapterExecutionOutput(
            dispatched = ok,
            isManualHandoff = ok,
            message = msg,
            outputData = mapOf("target" to target)
        )
    }

    private fun executeAnswerCall(): AdapterExecutionOutput {
        val manager = callManager ?: return AdapterExecutionOutput(
            dispatched = false,
            message = "Call manager unavailable; set NEXOR as default Phone app to answer calls."
        )
        val ok = manager.answerCall()
        return AdapterExecutionOutput(
            dispatched = ok,
            message = if (ok) "Answering incoming call, Boss." else "No ringing call found to answer."
        )
    }

    private fun executeEndCall(): AdapterExecutionOutput {
        val manager = callManager ?: return AdapterExecutionOutput(
            dispatched = false,
            message = "Call manager unavailable."
        )
        val ok = manager.disconnectCall()
        return AdapterExecutionOutput(
            dispatched = ok,
            message = if (ok) "Ending call, Boss." else "No active call found to end."
        )
    }

    private fun executeMuteCall(params: Map<String, String>): AdapterExecutionOutput {
        val manager = callManager ?: return AdapterExecutionOutput(dispatched = false, message = "Call manager unavailable.")
        val muted = params["muted"]?.toBooleanStrictOrNull() ?: true
        val ok = manager.setMuted(muted)
        return AdapterExecutionOutput(
            dispatched = ok,
            message = if (muted) "Call microphone muted, Boss." else "Call microphone unmuted, Boss."
        )
    }

    private fun executeSpeakerRoute(params: Map<String, String>): AdapterExecutionOutput {
        val manager = callManager ?: return AdapterExecutionOutput(dispatched = false, message = "Call manager unavailable.")
        val enabled = params["enabled"]?.toBooleanStrictOrNull() ?: true
        val route = if (enabled) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE
        val ok = manager.switchAudioRoute(route)
        return AdapterExecutionOutput(
            dispatched = ok,
            message = if (enabled) "Switched call audio to speakerphone, Boss." else "Switched call audio to earpiece, Boss."
        )
    }

    private fun executeHoldCall(): AdapterExecutionOutput {
        val manager = callManager ?: return AdapterExecutionOutput(dispatched = false, message = "Call manager unavailable.")
        val ok = manager.toggleHold()
        return AdapterExecutionOutput(
            dispatched = ok,
            message = if (ok) "Toggled call hold state, Boss." else "Unable to toggle call hold right now."
        )
    }
}
