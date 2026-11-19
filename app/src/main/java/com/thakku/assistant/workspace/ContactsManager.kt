package com.thakku.assistant.workspace

import android.content.Context
import android.provider.ContactsContract
import android.util.Log
import com.thakku.assistant.data.local.ContactEntity
import com.thakku.assistant.data.local.ThakkuDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "ContactsManager"
private const val PREFS_NAME = "thakku_contacts_preferences"
private const val PREF_KEY_ENABLED = "pref_enabled_contacts"
private const val PREF_KEY_TONES = "pref_contact_tones"
private const val PREF_KEY_PERSONAL_CHAT = "pref_personal_chat_active"
private const val PREF_KEY_OWNER_NAME = "pref_owner_name"
private const val PREF_KEY_REPLY_TO_ALL = "pref_reply_to_all_whatsapp"
private const val PREF_KEY_MIGRATION_DONE = "pref_room_migration_completed_v1"

data class DeviceContact(
    val id: String,
    val name: String,
    val phoneNumber: String,
    val isAutoReplyEnabled: Boolean = false, // Master toggle: Thakku WhatsApp Bot enabled
    val isPersonalChatActive: Boolean = false, // When true: contact requested personal chat; Thakku stays silent!
    val customContext: String = "Friendly and natural",
    val isFromDevice: Boolean = false,
    val lastHandoverTime: Long = 0L,
    val lastHandoverMessage: String = ""
) {
    fun toEntity(): ContactEntity {
        return ContactEntity(
            id = id,
            name = name,
            phoneNumber = phoneNumber,
            normalizedPhone = ContactsManager.normalizePhone(phoneNumber),
            normalizedName = ContactsManager.normalizeName(name),
            isAutoReplyEnabled = isAutoReplyEnabled,
            isPersonalChatActive = isPersonalChatActive,
            customContext = customContext,
            isFromDevice = isFromDevice,
            lastHandoverTime = lastHandoverTime,
            lastHandoverMessage = lastHandoverMessage,
            updatedAt = System.currentTimeMillis()
        )
    }
}

fun ContactEntity.toDeviceContact(): DeviceContact {
    return DeviceContact(
        id = id,
        name = name,
        phoneNumber = phoneNumber,
        isAutoReplyEnabled = isAutoReplyEnabled,
        isPersonalChatActive = isPersonalChatActive,
        customContext = customContext,
        isFromDevice = isFromDevice,
        lastHandoverTime = lastHandoverTime,
        lastHandoverMessage = lastHandoverMessage
    )
}

class ContactsManager(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    companion object {
        fun normalizePhone(phone: String): String {
            val digits = phone.filter { it.isDigit() }
            return if (digits.length >= 10) digits.takeLast(10) else digits
        }

        fun normalizeName(name: String): String {
            return name.trim().lowercase()
                .replace(Regex("""\s*\(\d+.*?\)$"""), "")
                .trim()
        }

        fun canonicalId(name: String, phone: String): String {
            val normPhone = normalizePhone(phone)
            return if (normPhone.length >= 7) {
                "phone_$normPhone"
            } else {
                "name_${normalizeName(name).replace(Regex("""[^a-z0-9]"""), "_")}"
            }
        }
    }

    private val defaultInitialContacts = listOf(
        DeviceContact(
            id = "default-1",
            name = "Mom",
            phoneNumber = "+91 98765 43210",
            isAutoReplyEnabled = true,
            isPersonalChatActive = false,
            customContext = "Warm, loving, studying in library with Thakku"
        ),
        DeviceContact(
            id = "default-2",
            name = "Aarav (Project Lead)",
            phoneNumber = "+91 98888 77777",
            isAutoReplyEnabled = true,
            isPersonalChatActive = false,
            customContext = "Professional, finalizing project milestones"
        ),
        DeviceContact(
            id = "default-3",
            name = "Study Group (Physics)",
            phoneNumber = "+91 91234 56789",
            isAutoReplyEnabled = false,
            isPersonalChatActive = false,
            customContext = "Helpful student classmate"
        ),
        DeviceContact(
            id = "default-4",
            name = "Professor Sharma",
            phoneNumber = "+91 94444 33333",
            isAutoReplyEnabled = false,
            isPersonalChatActive = false,
            customContext = "Respectful, academic"
        ),
        DeviceContact(
            id = "default-5",
            name = "Priya (Bestie)",
            phoneNumber = "+91 97777 66666",
            isAutoReplyEnabled = false,
            isPersonalChatActive = false,
            customContext = "Casual, playful banter"
        )
    )

    private val _contacts = MutableStateFlow<List<DeviceContact>>(loadInitialContactsFast())
    val contacts: StateFlow<List<DeviceContact>> = _contacts.asStateFlow()

    private val _isReplyToAllEnabled = MutableStateFlow(prefs.getBoolean(PREF_KEY_REPLY_TO_ALL, false))
    val isReplyToAllEnabled: StateFlow<Boolean> = _isReplyToAllEnabled.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    init {
        scope.launch {
            migrateAndSyncRoom()
        }
    }

    private fun loadInitialContactsFast(): List<DeviceContact> {
        val enabledSet = prefs.getStringSet(PREF_KEY_ENABLED, null)
        val personalChatSet = prefs.getStringSet(PREF_KEY_PERSONAL_CHAT, emptySet()) ?: emptySet()
        val tonesMap = prefs.getStringSet(PREF_KEY_TONES, emptySet())?.associate { entry ->
            val split = entry.split("|", limit = 2)
            if (split.size == 2) split[0] to split[1] else "" to ""
        } ?: emptyMap()

        return defaultInitialContacts.map { contact ->
            val isEnabled = if (enabledSet != null) {
                enabledSet.contains(contact.id) ||
                enabledSet.contains(contact.name.lowercase()) ||
                enabledSet.contains(normalizePhone(contact.phoneNumber))
            } else {
                contact.isAutoReplyEnabled
            }
            val isPersonalChat = personalChatSet.contains(contact.id) || personalChatSet.contains(contact.name.lowercase())
            val tone = tonesMap[contact.id] ?: contact.customContext
            contact.copy(
                isAutoReplyEnabled = isEnabled,
                isPersonalChatActive = isPersonalChat,
                customContext = tone
            )
        }
    }

    private suspend fun migrateAndSyncRoom() = withContext(Dispatchers.IO) {
        try {
            val roomContacts = dao.getAllContacts()
            if (roomContacts.isEmpty()) {
                // Perform one-time safe migration from SharedPreferences / defaults into Room
                val initialEntities = _contacts.value.map { it.toEntity() }
                dao.insertContacts(initialEntities)
                prefs.edit().putBoolean(PREF_KEY_MIGRATION_DONE, true).apply()
                Log.i(TAG, "Migrated ${initialEntities.size} contacts into Room SQLite.")
            } else {
                // Load authoritative records from Room SQLite
                val loaded = roomContacts.map { it.toDeviceContact() }
                _contacts.value = loaded
                persistBackupToPrefs(loaded)
                Log.i(TAG, "Loaded ${loaded.size} authoritative contacts from Room SQLite.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in migrateAndSyncRoom: ${e.message}", e)
        }
    }

    fun reloadFromDatabaseSync() {
        runBlocking(Dispatchers.IO) {
            val roomContacts = dao.getAllContacts()
            if (roomContacts.isNotEmpty()) {
                _contacts.value = roomContacts.map { it.toDeviceContact() }
            }
        }
    }

    private fun persistBackupToPrefs(contactsList: List<DeviceContact>) {
        val enabledIds = contactsList.filter { it.isAutoReplyEnabled }.flatMap { listOf(it.id, it.name.lowercase(), normalizePhone(it.phoneNumber)) }.toSet()
        val personalChatIds = contactsList.filter { it.isPersonalChatActive }.flatMap { listOf(it.id, it.name.lowercase()) }.toSet()
        val toneEntries = contactsList.map { "${it.id}|${it.customContext}" }.toSet()

        prefs.edit()
            .putStringSet(PREF_KEY_ENABLED, enabledIds)
            .putStringSet(PREF_KEY_PERSONAL_CHAT, personalChatIds)
            .putStringSet(PREF_KEY_TONES, toneEntries)
            .apply()
    }

    fun getOwnerName(): String {
        return prefs.getString(PREF_KEY_OWNER_NAME, "Naveen") ?: "Naveen"
    }

    fun setOwnerName(newName: String) {
        if (newName.isNotBlank()) {
            prefs.edit().putString(PREF_KEY_OWNER_NAME, newName.trim()).apply()
        }
    }

    fun isAutoReplyToAllEnabled(): Boolean = _isReplyToAllEnabled.value

    fun setAutoReplyToAll(enabled: Boolean) {
        _isReplyToAllEnabled.value = enabled
        prefs.edit().putBoolean(PREF_KEY_REPLY_TO_ALL, enabled).apply()
    }

    fun hasContactsPermission(): Boolean {
        return androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_CONTACTS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun toggleContactAutoReply(contactId: String) {
        var updatedContact: DeviceContact? = null
        _contacts.value = _contacts.value.map { contact ->
            if (contact.id == contactId) {
                val newStatus = !contact.isAutoReplyEnabled
                val updated = contact.copy(isAutoReplyEnabled = newStatus)
                updatedContact = updated
                updated
            } else contact
        }

        persistBackupToPrefs(_contacts.value)

        updatedContact?.let { contact ->
            scope.launch {
                dao.setContactAutoReply(contact.id, contact.isAutoReplyEnabled, System.currentTimeMillis())
            }
        }
    }

    fun setPersonalChatMode(contactIdOrName: String, active: Boolean, handoverReason: String = "") {
        val query = contactIdOrName.trim().lowercase()
        val updatedContacts = mutableListOf<DeviceContact>()
        var found = false
        _contacts.value = _contacts.value.map { contact ->
            val matches = contact.id == contactIdOrName ||
                    contact.name.lowercase() == query ||
                    contact.phoneNumber.filter { it.isDigit() } == query.filter { it.isDigit() }
            if (matches) {
                found = true
                val updated = contact.copy(
                    isPersonalChatActive = active,
                    lastHandoverTime = if (active) System.currentTimeMillis() else contact.lastHandoverTime,
                    lastHandoverMessage = if (active && handoverReason.isNotBlank()) handoverReason else contact.lastHandoverMessage
                )
                updatedContacts.add(updated)
                updated
            } else contact
        }

        if (!found && active) {
            val newContact = DeviceContact(
                id = canonicalId(contactIdOrName, ""),
                name = contactIdOrName,
                phoneNumber = "",
                isAutoReplyEnabled = true,
                isPersonalChatActive = true,
                customContext = "Friendly Manglish",
                lastHandoverTime = System.currentTimeMillis(),
                lastHandoverMessage = handoverReason
            )
            _contacts.value = _contacts.value + newContact
            updatedContacts.add(newContact)
            scope.launch {
                dao.insertContacts(listOf(newContact.toEntity()))
            }
        }

        persistBackupToPrefs(_contacts.value)

        scope.launch {
            for (contact in updatedContacts) {
                dao.setPersonalChatMode(
                    contact.id,
                    active,
                    contact.lastHandoverTime,
                    contact.lastHandoverMessage,
                    System.currentTimeMillis()
                )
            }
        }
    }

    fun isPersonalChatActive(senderNameOrPhone: String): Boolean {
        val contact = findContact(senderNameOrPhone)
        if (contact != null) return contact.isPersonalChatActive
        val set = prefs.getStringSet(PREF_KEY_PERSONAL_CHAT, emptySet()) ?: emptySet()
        val clean = senderNameOrPhone.trim().lowercase()
        return set.contains(senderNameOrPhone) || set.contains(clean)
    }

    fun findContact(senderNameOrPhone: String): DeviceContact? {
        val rawQuery = senderNameOrPhone.trim().lowercase()
        if (rawQuery.isBlank() || rawQuery == "whatsapp" || rawQuery == "whatsapp web" || rawQuery.contains("new messages")) return null

        // Strip WhatsApp message count suffixes like "Mom (2 messages)" -> "mom"
        val query = rawQuery.replace(Regex("""\s*\(\d+.*?\)$"""), "").trim()
        val queryPhone = normalizePhone(query)
        val queryName = normalizeName(query)

        return _contacts.value.find { contact ->
            val cName = contact.name.trim().lowercase()
            val cPhone = normalizePhone(contact.phoneNumber)

            val phoneMatch = cPhone.isNotEmpty() && queryPhone.length >= 6 &&
                    (cPhone.endsWith(queryPhone) || queryPhone.endsWith(cPhone))

            val nameMatch = if (cName == query || normalizeName(contact.name) == queryName) {
                true
            } else if (cName.length >= 3 && query.startsWith(cName)) {
                true
            } else if (query.length >= 3 && cName.startsWith(query)) {
                true
            } else if (contact.id == query) {
                true
            } else {
                false
            }
            nameMatch || phoneMatch
        }
    }

    fun enableContactAutoReply(senderNameOrPhone: String) {
        val contact = findContact(senderNameOrPhone)
        if (contact != null) {
            _contacts.value = _contacts.value.map {
                if (it.id == contact.id) it.copy(isAutoReplyEnabled = true, isPersonalChatActive = false) else it
            }
            scope.launch {
                dao.setContactAutoReply(contact.id, true, System.currentTimeMillis())
            }
        } else {
            addManualContact(name = senderNameOrPhone, phoneNumber = "", tone = "Friendly Manglish")
        }
        persistBackupToPrefs(_contacts.value)
    }

    fun disableContactAutoReply(senderNameOrPhone: String) {
        val contact = findContact(senderNameOrPhone)
        if (contact != null) {
            _contacts.value = _contacts.value.map {
                if (it.id == contact.id) it.copy(isAutoReplyEnabled = false) else it
            }
            scope.launch {
                dao.setContactAutoReply(contact.id, false, System.currentTimeMillis())
            }
            persistBackupToPrefs(_contacts.value)
        }
    }

    fun checkIfMessageRequestsPersonalChat(messageText: String): Boolean {
        val lower = messageText.lowercase().trim()
        val owner = getOwnerName().lowercase()
        // Standalone PM command or explicit personal chat request
        if (lower == "pm" || lower == "#pm" || lower == "dm") return true
        val triggers = listOf(
            "personal", "personally", "talk to him", "talk to $owner",
            "speak to him", "speak to $owner", "call him",
            "private chat", "human", "let me talk", "can i talk", "urgent",
            "want to talk", "talk directly", "#personal", "handover", "avanod paray", "avanodu paray"
        )
        return triggers.any { lower.contains(it) }
    }

    fun checkIfStandalonePm(messageText: String): Boolean {
        val lower = messageText.lowercase().trim()
        return lower == "pm" || lower == "#pm" || lower == "dm"
    }

    fun checkIfMessageResumesAiBot(messageText: String): Boolean {
        val lower = messageText.lowercase().trim()
        return lower == "bot" || lower == "#bot" || lower == "bot on" ||
                lower == "start bot" || lower == "resume bot" || lower == "bot mode"
    }

    fun checkIfMessageDisablesAiBot(messageText: String): Boolean {
        val lower = messageText.lowercase().trim()
        return lower == "bot off" || lower == "#bot off" || lower == "stop bot" || lower == "pause bot"
    }

    fun getBotResumedMessage(): String {
        return "🤖: Sheri machu, njan ivide und 😄"
    }

    fun getBotDisabledMessage(): String {
        return "🤖: Sheri da, bot off aakki."
    }

    fun getPersonalChatHandoverMessage(): String {
        return "🤖: ok da, njan parayam avanod pm cheyyan."
    }

    fun updateContactTone(contactId: String, newTone: String) {
        if (newTone.isBlank()) return
        var targetEntity: ContactEntity? = null
        _contacts.value = _contacts.value.map { contact ->
            if (contact.id == contactId) {
                val updated = contact.copy(customContext = newTone.trim())
                targetEntity = updated.toEntity()
                updated
            } else contact
        }
        persistBackupToPrefs(_contacts.value)
        targetEntity?.let { entity ->
            scope.launch {
                dao.updateContact(entity)
            }
        }
    }

    fun toggleAllContacts(enable: Boolean) {
        _contacts.value = _contacts.value.map { it.copy(isAutoReplyEnabled = enable) }
        persistBackupToPrefs(_contacts.value)
        scope.launch {
            _contacts.value.forEach { c ->
                dao.setContactAutoReply(c.id, enable, System.currentTimeMillis())
            }
        }
    }

    fun addManualContact(name: String, phoneNumber: String, tone: String = "Polite and friendly") {
        if (name.isBlank()) return
        val newContact = DeviceContact(
            id = canonicalId(name, phoneNumber),
            name = name.trim(),
            phoneNumber = phoneNumber.trim().ifBlank { "+91 90000 00000" },
            isAutoReplyEnabled = true,
            isPersonalChatActive = false,
            customContext = tone.trim(),
            isFromDevice = false
        )
        // Avoid duplicate by ID
        _contacts.value = listOf(newContact) + _contacts.value.filterNot { it.id == newContact.id }
        persistBackupToPrefs(_contacts.value)
        scope.launch {
            dao.insertContact(newContact.toEntity())
        }
    }

    fun deleteContact(contactId: String) {
        _contacts.value = _contacts.value.filterNot { it.id == contactId }
        persistBackupToPrefs(_contacts.value)
        scope.launch {
            dao.deleteContact(contactId)
        }
    }

    fun isContactAutoReplyEnabled(senderNameOrPhone: String): Boolean {
        if (senderNameOrPhone.isBlank()) return false
        val cleanSender = senderNameOrPhone.trim().lowercase()
        if (cleanSender == "whatsapp" || cleanSender == "whatsapp web" || cleanSender.contains("new messages")) return false
        if (_isReplyToAllEnabled.value) return true
        return findContact(senderNameOrPhone)?.isAutoReplyEnabled ?: false
    }

    fun getContactCustomContext(senderNameOrPhone: String): String {
        return findContact(senderNameOrPhone)?.customContext ?: "Polite, concise personal assistant reply"
    }

    suspend fun syncDeviceContacts(): Int = withContext(Dispatchers.IO) {
        _isSyncing.value = true
        var count = 0
        try {
            val contentResolver = context.contentResolver
            val cursor = contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )

            // Current authoritative state in Room / memory
            val current = _contacts.value
            val currentEnabledMap = current.associate { it.id to it.isAutoReplyEnabled } +
                    current.associate { normalizePhone(it.phoneNumber) to it.isAutoReplyEnabled } +
                    current.associate { normalizeName(it.name) to it.isAutoReplyEnabled }
            val currentTonesMap = current.associate { it.id to it.customContext } +
                    current.associate { normalizeName(it.name) to it.customContext }

            val syncedList = mutableListOf<DeviceContact>()

            cursor?.use {
                val nameIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                while (it.moveToNext()) {
                    val name = if (nameIndex >= 0) it.getString(nameIndex) ?: "Contact" else "Contact"
                    val number = if (numberIndex >= 0) it.getString(numberIndex) ?: "" else ""
                    val cId = canonicalId(name, number)
                    val normPhone = normalizePhone(number)
                    val normName = normalizeName(name)

                    // Don't add duplicate names or phones
                    if (syncedList.none { c -> normalizeName(c.name) == normName || (normPhone.isNotEmpty() && normalizePhone(c.phoneNumber) == normPhone) }) {
                        // PRESERVE user toggle! Check by canonical id, normalized phone, or normalized name
                        val isPreviouslyEnabled = currentEnabledMap[cId] ?:
                                currentEnabledMap[normPhone] ?:
                                currentEnabledMap[normName] ?: false
                        val previousTone = currentTonesMap[cId] ?:
                                currentTonesMap[normName] ?: "Friendly and helpful personal assistant reply"

                        syncedList.add(
                            DeviceContact(
                                id = cId,
                                name = name,
                                phoneNumber = number,
                                isAutoReplyEnabled = isPreviouslyEnabled,
                                customContext = previousTone,
                                isFromDevice = true
                            )
                        )
                        count++
                    }
                }
            }

            if (syncedList.isNotEmpty()) {
                // Merge with any custom contacts not present on device
                val customOnly = current.filterNot { c ->
                    syncedList.any { s ->
                        normalizeName(s.name) == normalizeName(c.name) ||
                        (normalizePhone(s.phoneNumber).isNotEmpty() && normalizePhone(s.phoneNumber) == normalizePhone(c.phoneNumber))
                    }
                }
                val merged = customOnly + syncedList
                _contacts.value = merged
                persistBackupToPrefs(merged)
                dao.insertContacts(merged.map { it.toEntity() })
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Contacts permission not granted yet, retaining pre-configured list", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read contacts", e)
        } finally {
            _isSyncing.value = false
        }
        count
    }
}
