package com.example.data.repository

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PhoneContact(
    val contactId: Long,
    val lookupKey: String,
    val displayName: String,
    val phoneNumber: String,
    val label: String = "Mobile",
    val photoUri: String? = null,
    val isStarred: Boolean = false
)

data class PhoneRecentCall(
    val id: Long,
    val name: String,
    val number: String,
    val callType: Int,
    val dateMs: Long,
    val durationSeconds: Long,
    val simLabel: String? = null
)

data class SimSlotOption(
    val slotIndex: Int,
    val label: String,
    val carrierName: String,
    val accountHandle: PhoneAccountHandle? = null
)

/**
 * Real Android ContentProvider & Telecom repository backing Phone Hub tabs:
 * Contacts CRUD, Favourites starring, Call Log queries, and Dual-SIM slot discovery.
 * Every system query gracefully handles missing runtime permissions or SecurityExceptions.
 */
class PhoneContactsRecentsRepository(private val context: Context) {

    fun hasReadContacts(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasWriteContacts(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasReadCallLog(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    fun hasReadPhoneState(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("Range")
    suspend fun loadContacts(limit: Int = 250): List<PhoneContact> = withContext(Dispatchers.IO) {
        if (!hasReadContacts()) return@withContext emptyList()
        val seenKeys = mutableSetOf<String>()
        val results = mutableListOf<PhoneContact>()
        try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
                ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
                ContactsContract.CommonDataKinds.Phone.STARRED
            )
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val lookupIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
                val photoIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
                val starredIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)

                while (cursor.moveToNext() && results.size < limit) {
                    val contactId = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val lookupKey = if (lookupIdx >= 0) cursor.getString(lookupIdx).orEmpty() else ""
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                    val number = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
                    if (name.isBlank() && number.isBlank()) continue
                    val type = if (typeIdx >= 0) cursor.getInt(typeIdx) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    val customLabel = if (labelIdx >= 0) cursor.getString(labelIdx) else null
                    val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        context.resources,
                        type,
                        customLabel
                    )?.toString()?.takeIf { it.isNotBlank() } ?: "Mobile"
                    val photoUri = if (photoIdx >= 0) cursor.getString(photoIdx)?.takeIf { it.isNotBlank() } else null
                    val isStarred = starredIdx >= 0 && cursor.getInt(starredIdx) == 1

                    val dedupKey = "${contactId}:${number.filter { it.isDigit() || it == '+' }}"
                    if (seenKeys.add(dedupKey)) {
                        results.add(
                            PhoneContact(
                                contactId = contactId,
                                lookupKey = lookupKey,
                                displayName = name.ifBlank { number },
                                phoneNumber = number,
                                label = label,
                                photoUri = photoUri,
                                isStarred = isStarred
                            )
                        )
                    }
                }
            }
        } catch (_: SecurityException) {
            return@withContext emptyList()
        } catch (_: Exception) {
            return@withContext results
        }
        results
    }

    suspend fun loadFavourites(): List<PhoneContact> =
        loadContacts().filter { it.isStarred }

    suspend fun setStarred(contactId: Long, starred: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!hasWriteContacts()) return@withContext false
        try {
            val values = ContentValues().apply {
                put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
            }
            val updated = context.contentResolver.update(
                ContactsContract.Contacts.CONTENT_URI,
                values,
                "${ContactsContract.Contacts._ID} = ?",
                arrayOf(contactId.toString())
            )
            updated > 0
        } catch (_: Exception) {
            false
        }
    }

    suspend fun createContact(name: String, number: String): Boolean = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val cleanNumber = number.trim()
        if (cleanName.isBlank() || cleanNumber.isBlank() || !hasWriteContacts()) return@withContext false
        try {
            val ops = arrayListOf<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                    .build()
            )
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                    .build()
            )
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                    )
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanNumber)
                    .withValue(
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    )
                    .build()
            )
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun updateContact(contactId: Long, newName: String, newNumber: String): Boolean = withContext(Dispatchers.IO) {
        val cleanName = newName.trim()
        val cleanNumber = newNumber.trim()
        if (cleanName.isBlank() || cleanNumber.isBlank() || !hasWriteContacts()) return@withContext false
        try {
            val ops = arrayListOf<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                        "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                        arrayOf(
                            contactId.toString(),
                            ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                        )
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                    .build()
            )
            ops.add(
                ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                        "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                        arrayOf(
                            contactId.toString(),
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                        )
                    )
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanNumber)
                    .build()
            )
            val results = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            results.any { (it.count ?: 0) > 0 }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Only called from explicit user UI confirmation dialogs — never triggered silently or autonomously.
     */
    suspend fun deleteContact(lookupKey: String, contactId: Long): Boolean = withContext(Dispatchers.IO) {
        if (!hasWriteContacts()) return@withContext false
        try {
            val uri = if (lookupKey.isNotBlank()) {
                ContactsContract.Contacts.getLookupUri(contactId, lookupKey)
            } else {
                android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            } ?: return@withContext false
            context.contentResolver.delete(uri, null, null) > 0
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("Range")
    suspend fun loadRecentCalls(
        keepHistory: Boolean = true,
        showMissed: Boolean = true,
        limit: Int = 100
    ): List<PhoneRecentCall> = withContext(Dispatchers.IO) {
        if (!keepHistory || !hasReadCallLog()) return@withContext emptyList()
        val list = mutableListOf<PhoneRecentCall>()
        try {
            val projection = arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.NUMBER,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
                CallLog.Calls.PHONE_ACCOUNT_ID
            )
            val selection = if (!showMissed) "${CallLog.Calls.TYPE} != ?" else null
            val selectionArgs = if (!showMissed) arrayOf(CallLog.Calls.MISSED_TYPE.toString()) else null
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${CallLog.Calls.DEFAULT_SORT_ORDER} LIMIT $limit"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(CallLog.Calls._ID)
                val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)
                val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = cursor.getColumnIndex(CallLog.Calls.DURATION)
                val acctIdx = cursor.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else list.size.toLong()
                    val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().ifBlank { "Unknown" } else "Unknown"
                    val cachedName = if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } else null
                    val callType = if (typeIdx >= 0) cursor.getInt(typeIdx) else CallLog.Calls.INCOMING_TYPE
                    val dateMs = if (dateIdx >= 0) cursor.getLong(dateIdx) else System.currentTimeMillis()
                    val dur = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                    val acctId = if (acctIdx >= 0) cursor.getString(acctIdx).orEmpty() else ""
                    val simLabel = when {
                        acctId.contains("1") -> "SIM 2"
                        acctId.isNotBlank() -> "SIM 1"
                        else -> null
                    }
                    list.add(
                        PhoneRecentCall(
                            id = id,
                            name = cachedName ?: num,
                            number = num,
                            callType = callType,
                            dateMs = dateMs,
                            durationSeconds = dur,
                            simLabel = simLabel
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            return@withContext emptyList()
        } catch (_: Exception) {
            return@withContext list
        }
        list
    }

    @SuppressLint("MissingPermission")
    suspend fun loadSimSlots(): List<SimSlotOption> = withContext(Dispatchers.IO) {
        val options = mutableListOf<SimSlotOption>()
        try {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val handles = if (hasReadPhoneState() && telecomManager != null) {
                telecomManager.callCapablePhoneAccounts
            } else {
                emptyList()
            }

            if (handles.isNotEmpty() && telecomManager != null) {
                handles.forEachIndexed { idx, handle ->
                    val acct = telecomManager.getPhoneAccount(handle)
                    val carrier = acct?.label?.toString()?.takeIf { it.isNotBlank() }
                        ?: "Carrier ${idx + 1}"
                    options.add(
                        SimSlotOption(
                            slotIndex = idx,
                            label = "SIM ${idx + 1}",
                            carrierName = carrier,
                            accountHandle = handle
                        )
                    )
                }
            } else if (hasReadPhoneState()) {
                val subManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
                val activeSubs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                    subManager?.activeSubscriptionInfoList.orEmpty()
                } else {
                    emptyList()
                }
                activeSubs.forEachIndexed { idx, sub ->
                    val slotIdx = sub.simSlotIndex.coerceAtLeast(idx)
                    val carrier = sub.displayName?.toString()?.takeIf { it.isNotBlank() }
                        ?: sub.carrierName?.toString()?.takeIf { it.isNotBlank() }
                        ?: "Carrier ${slotIdx + 1}"
                    options.add(
                        SimSlotOption(
                            slotIndex = slotIdx,
                            label = "SIM ${slotIdx + 1}",
                            carrierName = carrier,
                            accountHandle = null
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            // Permission unavailable — fallback cleanly below
        } catch (_: Exception) {
            // Device-specific Telecom fallback
        }

        if (options.isEmpty()) {
            options.add(SimSlotOption(slotIndex = 0, label = "SIM 1", carrierName = "Primary SIM"))
            options.add(SimSlotOption(slotIndex = 1, label = "SIM 2", carrierName = "Secondary SIM"))
        }
        options
    }
}
