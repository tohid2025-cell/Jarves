package com.example.phone

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.example.data.local.PhoneControlPreferences
import com.example.i18n.AppStrings
import com.example.model.AppLanguage
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed class PhoneActionOutcome {
    data class Executed(val spokenReply: String, val keepMicClosedBrief: Boolean = false) : PhoneActionOutcome()
    data class DisambiguationNeeded(
        val spokenPrompt: String,
        val candidates: List<ContactEntry>
    ) : PhoneActionOutcome()
    data class FeatureDisabledOrPermissionMissing(
        val spokenPrompt: String,
        val openPhoneControlSettings: Boolean = false,
        val openAccessibilitySettings: Boolean = false
    ) : PhoneActionOutcome()
    data class Failed(val spokenReason: String) : PhoneActionOutcome()
}

/**
 * Executes verified owner Phone Control commands purely with native Android APIs and Intents.
 */
class PhoneActionExecutor(private val context: Context) {

    private val appContext = context.applicationContext

    fun execute(
        action: PhoneAction,
        prefs: PhoneControlPreferences,
        language: AppLanguage
    ): PhoneActionOutcome {
        val strings = AppStrings.forLanguage(language)
        val isBn = language == AppLanguage.BENGALI

        return when (action) {
            is PhoneAction.CallContact -> {
                if (!prefs.callsEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledCalls,
                        openPhoneControlSettings = true
                    )
                }
                if (!hasPerm(Manifest.permission.CALL_PHONE)) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phonePermissionMissingCalls,
                        openPhoneControlSettings = true
                    )
                }
                if (!prefs.contactsEnabled || !hasPerm(Manifest.permission.READ_CONTACTS)) {
                    // Check if target is raw phone digits
                    val digits = action.targetQuery.filter { it.isDigit() || it == '+' }
                    if (digits.length >= 4) {
                        return placeDirectCall(ContactEntry(digits, digits), isBn)
                    }
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phonePermissionMissingContacts,
                        openPhoneControlSettings = true
                    )
                }
                val digits = action.targetQuery.filter { it.isDigit() || it == '+' }
                if (digits.length >= 6 && digits.length >= action.targetQuery.count { !it.isWhitespace() } - 1) {
                    return placeDirectCall(ContactEntry(digits, digits), isBn)
                }
                val contacts = queryAllPhoneContacts()
                val matches = PhoneCommandParser.findMatchingContacts(action.targetQuery, contacts)
                when {
                    matches.isEmpty() -> PhoneActionOutcome.Failed(
                        if (isBn) "\"${action.targetQuery}\" নামে কোনো কন্টাক্ট খুঁজে পাইনি।"
                        else "Could not find a contact named ${action.targetQuery}."
                    )
                    matches.size == 1 -> placeDirectCall(matches.first(), isBn)
                    else -> {
                        val top = matches.take(4)
                        val optionsText = top.mapIndexed { idx, c ->
                            "${idx + 1}. ${c.displayName} (${c.phoneNumber})"
                        }.joinToString(", ")
                        val prompt = if (isBn) {
                            "একাধিক নাম পাওয়া গেছে। কাকে কল দেব? $optionsText"
                        } else {
                            "Multiple contacts matched. Which one should I call? $optionsText"
                        }
                        PhoneActionOutcome.DisambiguationNeeded(prompt, top)
                    }
                }
            }

            PhoneAction.AnswerIncomingCall -> {
                if (!prefs.callsEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledCalls,
                        openPhoneControlSettings = true
                    )
                }
                if (!hasPerm(Manifest.permission.ANSWER_PHONE_CALLS) || !hasPerm(Manifest.permission.READ_PHONE_STATE)) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phonePermissionMissingAnswerCall,
                        openPhoneControlSettings = true
                    )
                }
                answerRingingCall(isBn)
            }

            PhoneAction.EndIncomingCall -> {
                if (!prefs.callsEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledCalls,
                        openPhoneControlSettings = true
                    )
                }
                if (!hasPerm(Manifest.permission.ANSWER_PHONE_CALLS) || !hasPerm(Manifest.permission.READ_PHONE_STATE)) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phonePermissionMissingAnswerCall,
                        openPhoneControlSettings = true
                    )
                }
                endCurrentCall(isBn)
            }

            is PhoneAction.ToggleSpeakerCall -> {
                if (!prefs.callsEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledCalls,
                        openPhoneControlSettings = true
                    )
                }
                setSpeakerphoneEnabled(action.enable, isBn)
            }

            is PhoneAction.SetTimer -> {
                if (!prefs.alarmsEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledAlarms,
                        openPhoneControlSettings = true
                    )
                }
                launchSetTimerIntent(action.durationSeconds, action.label, isBn)
            }

            is PhoneAction.SetAlarm -> {
                if (!prefs.alarmsEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledAlarms,
                        openPhoneControlSettings = true
                    )
                }
                launchSetAlarmIntent(action.hour24, action.minute, action.label, isBn)
            }

            PhoneAction.DismissAlarm -> {
                if (!prefs.alarmsEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledAlarms,
                        openPhoneControlSettings = true
                    )
                }
                dismissActiveAlarmIntent(isBn)
            }

            PhoneAction.ReadTodayEvents -> {
                if (!prefs.calendarEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledCalendar,
                        openPhoneControlSettings = true
                    )
                }
                if (!hasPerm(Manifest.permission.READ_CALENDAR)) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phonePermissionMissingCalendar,
                        openPhoneControlSettings = true
                    )
                }
                readTodaysCalendarEvents(isBn)
            }

            is PhoneAction.AddCalendarEvent -> {
                if (!prefs.calendarEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledCalendar,
                        openPhoneControlSettings = true
                    )
                }
                if (!hasPerm(Manifest.permission.WRITE_CALENDAR) || !hasPerm(Manifest.permission.READ_CALENDAR)) {
                    return launchCalendarInsertFallback(action, isBn)
                }
                insertCalendarEvent(action, isBn)
            }

            is PhoneAction.NavigateTo -> {
                if (!prefs.navigationEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledNavigation,
                        openPhoneControlSettings = true
                    )
                }
                launchGoogleMapsNavigation(action.destination, isBn)
            }

            PhoneAction.LockPhoneScreen -> {
                if (!prefs.lockScreenEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledLock,
                        openPhoneControlSettings = true
                    )
                }
                if (!JarvisLockAccessibilityService.isEnabled(appContext)) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneAccessibilityMissingLock,
                        openAccessibilitySettings = true
                    )
                }
                if (JarvisLockAccessibilityService.requestLockScreen()) {
                    PhoneActionOutcome.Executed(
                        spokenReply = if (isBn) "ফোন লক করা হয়েছে।" else "Screen locked.",
                        keepMicClosedBrief = true
                    )
                } else {
                    PhoneActionOutcome.Failed(
                        if (isBn) "অ্যান্ড্রয়েড ৯ বা তার উপরের Accessibility সার্ভিস চালু থাকা দরকার।"
                        else "Could not lock screen; verify Accessibility service is active on Android 9+."
                    )
                }
            }

            is PhoneAction.OpenApp -> {
                if (!prefs.openAppsEnabled) {
                    return PhoneActionOutcome.FeatureDisabledOrPermissionMissing(
                        spokenPrompt = strings.phoneFeatureDisabledOpenApps,
                        openPhoneControlSettings = true
                    )
                }
                openInstalledApp(action.appQuery, isBn)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun placeDirectCall(entry: ContactEntry, isBn: Boolean): PhoneActionOutcome {
        return try {
            val intent = Intent(Intent.ACTION_CALL).apply {
                data = Uri.parse("tel:${Uri.encode(entry.phoneNumber)}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            PhoneActionOutcome.Executed(
                spokenReply = if (isBn) "${entry.displayName}-কে কল দিচ্ছি।" else "Calling ${entry.displayName}.",
                keepMicClosedBrief = true
            )
        } catch (e: Exception) {
            PhoneActionOutcome.Failed(
                if (isBn) "কল শুরু করা যায়নি: ${e.message}" else "Could not start call: ${e.message}"
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun answerRingingCall(isBn: Boolean): PhoneActionOutcome {
        return try {
            val tm = appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && tm != null) {
                @Suppress("DEPRECATION")
                tm.acceptRingingCall()
                PhoneActionOutcome.Executed(
                    spokenReply = if (isBn) "কল রিসিভ করা হয়েছে।" else "Call answered.",
                    keepMicClosedBrief = true
                )
            } else {
                PhoneActionOutcome.Failed(if (isBn) "এই ডিভাইসে কল ধরার সুবিধা নেই।" else "Call answering unavailable on this Android version.")
            }
        } catch (e: Exception) {
            PhoneActionOutcome.Failed(if (isBn) "কল ধরা যায়নি: ${e.message}" else "Failed to answer call: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun endCurrentCall(isBn: Boolean): PhoneActionOutcome {
        return try {
            val tm = appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && tm != null) {
                @Suppress("DEPRECATION")
                val ended = tm.endCall()
                if (ended) {
                    PhoneActionOutcome.Executed(if (isBn) "কল কেটে দেওয়া হয়েছে।" else "Call ended.")
                } else {
                    PhoneActionOutcome.Failed(if (isBn) "এখন কোনো সক্রিয় কল নেই।" else "No active call to end.")
                }
            } else {
                PhoneActionOutcome.Failed(if (isBn) "Android 9+ ছাড়া কল কাটা যাবে না।" else "Ending calls requires Android 9 or newer.")
            }
        } catch (e: Exception) {
            PhoneActionOutcome.Failed(if (isBn) "কল কাটা যায়নি: ${e.message}" else "Failed to end call: ${e.message}")
        }
    }

    private fun setSpeakerphoneEnabled(enable: Boolean, isBn: Boolean): PhoneActionOutcome {
        return try {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return PhoneActionOutcome.Failed("Audio service unavailable")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (enable) {
                    val speaker = am.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null) {
                        am.setCommunicationDevice(speaker)
                    }
                } else {
                    am.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = enable
            }
            PhoneActionOutcome.Executed(
                if (isBn) {
                    if (enable) "কল স্পিকার চালু হয়েছে।" else "কল স্পিকার বন্ধ করা হয়েছে।"
                } else {
                    if (enable) "Speakerphone turned on." else "Speakerphone turned off."
                }
            )
        } catch (e: Exception) {
            PhoneActionOutcome.Failed(e.message ?: "Speaker toggle failed")
        }
    }

    private fun launchSetTimerIntent(durationSeconds: Int, label: String?, isBn: Boolean): PhoneActionOutcome {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, durationSeconds)
                if (!label.isNullOrBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            val mins = durationSeconds / 60
            val secs = durationSeconds % 60
            val descBn = when {
                mins > 0 && secs > 0 -> "$mins মিনিট $secs সেকেন্ডের"
                mins > 0 -> "$mins মিনিটের"
                else -> "$secs সেকেন্ডের"
            }
            val descEn = when {
                mins > 0 && secs > 0 -> "$mins minutes $secs seconds"
                mins > 0 -> "$mins minute"
                else -> "$secs second"
            }
            PhoneActionOutcome.Executed(
                if (isBn) "$descBn টাইমার চালু করা হয়েছে।" else "$descEn timer started."
            )
        } catch (e: Exception) {
            PhoneActionOutcome.Failed(if (isBn) "টাইমার সেট করা যায়নি: ${e.message}" else "Could not set timer: ${e.message}")
        }
    }

    private fun launchSetAlarmIntent(hour24: Int, minute: Int, label: String?, isBn: Boolean): PhoneActionOutcome {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour24)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                if (!label.isNullOrBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            val formatted = String.format(Locale.US, "%02d:%02d", hour24, minute)
            PhoneActionOutcome.Executed(
                if (isBn) "$formatted সময়ে অ্যালার্ম সেট করা হয়েছে।" else "Alarm set for $formatted."
            )
        } catch (e: Exception) {
            PhoneActionOutcome.Failed(if (isBn) "অ্যালার্ম সেট করা যায়নি: ${e.message}" else "Could not set alarm: ${e.message}")
        }
    }

    private fun dismissActiveAlarmIntent(isBn: Boolean): PhoneActionOutcome {
        return try {
            val intent = Intent(AlarmClock.ACTION_DISMISS_ALARM).apply {
                putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_NEXT)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            PhoneActionOutcome.Executed(
                if (isBn) "অ্যালার্ম বন্ধ করার নির্দেশ পাঠানো হয়েছে।" else "Alarm dismissed."
            )
        } catch (_: Exception) {
            try {
                val show = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(show)
                PhoneActionOutcome.Executed(if (isBn) "অ্যালার্ম স্ক্রিন খুলেছি।" else "Opened alarms.")
            } catch (e2: Exception) {
                PhoneActionOutcome.Failed(if (isBn) "অ্যালার্ম বন্ধ করা যায়নি।" else "Could not dismiss alarm.")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun readTodaysCalendarEvents(isBn: Boolean): PhoneActionOutcome {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startMs = cal.timeInMillis
        val endMs = startMs + 24L * 60L * 60L * 1000L - 1L

        val events = mutableListOf<String>()
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        try {
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
                .appendPath(startMs.toString())
                .appendPath(endMs.toString())
                .build()
            val projection = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.ALL_DAY
            )
            appContext.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                while (cursor.moveToNext() && events.size < 6) {
                    val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else ""
                    val begin = if (beginIdx >= 0) cursor.getLong(beginIdx) else startMs
                    val allDay = if (allDayIdx >= 0) cursor.getInt(allDayIdx) == 1 else false
                    if (title.isNotBlank()) {
                        val whenStr = if (allDay) {
                            if (isBn) "সারাদিন" else "All day"
                        } else {
                            timeFmt.format(Date(begin))
                        }
                        events.add("$title ($whenStr)")
                    }
                }
            }
        } catch (e: Exception) {
            return PhoneActionOutcome.Failed(if (isBn) "ক্যালেন্ডার পড়া যায়নি: ${e.message}" else "Calendar read error: ${e.message}")
        }

        val reply = if (events.isEmpty()) {
            if (isBn) "আজকের ক্যালেন্ডারে কোনো ইভেন্ট নেই।" else "You have no calendar events today."
        } else {
            val joined = events.joinToString(", ")
            if (isBn) "আজকের ইভেন্টগুলো হলো: $joined" else "Today's events are: $joined"
        }
        return PhoneActionOutcome.Executed(reply)
    }

    @SuppressLint("MissingPermission")
    private fun insertCalendarEvent(action: PhoneAction.AddCalendarEvent, isBn: Boolean): PhoneActionOutcome {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, action.dayOffset)
            set(Calendar.HOUR_OF_DAY, action.hour24)
            set(Calendar.MINUTE, action.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startMs = cal.timeInMillis
        val endMs = startMs + 60L * 60L * 1000L

        val calendarId = queryPrimaryWritableCalendarId()
        if (calendarId != null) {
            try {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.DTSTART, startMs)
                    put(CalendarContract.Events.DTEND, endMs)
                    put(CalendarContract.Events.TITLE, action.title)
                    put(CalendarContract.Events.CALENDAR_ID, calendarId)
                    put(CalendarContract.Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().id)
                }
                val inserted = appContext.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                if (inserted != null) {
                    val timeFmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(startMs))
                    return PhoneActionOutcome.Executed(
                        if (isBn) "\"${action.title}\" ইভেন্ট $timeFmt-এ ক্যালেন্ডারে যোগ করা হয়েছে।"
                        else "Added event \"${action.title}\" on $timeFmt."
                    )
                }
            } catch (_: Exception) {
            }
        }
        return launchCalendarInsertFallback(action, isBn)
    }

    private fun launchCalendarInsertFallback(action: PhoneAction.AddCalendarEvent, isBn: Boolean): PhoneActionOutcome {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, action.dayOffset)
            set(Calendar.HOUR_OF_DAY, action.hour24)
            set(Calendar.MINUTE, action.minute)
            set(Calendar.SECOND, 0)
        }
        return try {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, action.title)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, cal.timeInMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, cal.timeInMillis + 3600_000L)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            PhoneActionOutcome.Executed(
                if (isBn) "\"${action.title}\" ইভেন্ট সেভ করার স্ক্রিন খুলেছি।"
                else "Opened calendar to save \"${action.title}\"."
            )
        } catch (e: Exception) {
            PhoneActionOutcome.Failed(if (isBn) "ক্যালেন্ডার ইভেন্ট তৈরি করা যায়নি।" else "Could not open calendar event.")
        }
    }

    @SuppressLint("MissingPermission")
    private fun queryPrimaryWritableCalendarId(): Long? {
        return try {
            val uri = CalendarContract.Calendars.CONTENT_URI
            val projection = arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.IS_PRIMARY
            )
            val selection = "${CalendarContract.Calendars.VISIBLE} = 1 AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}"
            appContext.contentResolver.query(uri, projection, selection, null, null)?.use { c ->
                var fallbackId: Long? = null
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val isPrimary = c.getInt(1) == 1
                    if (isPrimary) return id
                    if (fallbackId == null) fallbackId = id
                }
                fallbackId
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun launchGoogleMapsNavigation(destination: String, isBn: Boolean): PhoneActionOutcome {
        val encoded = Uri.encode(destination)
        return try {
            val mapsIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded")).apply {
                setPackage("com.google.android.apps.maps")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (mapsIntent.resolveActivity(appContext.packageManager) != null) {
                appContext.startActivity(mapsIntent)
            } else {
                val webMaps = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$encoded")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                appContext.startActivity(webMaps)
            }
            PhoneActionOutcome.Executed(
                if (isBn) "$destination যাওয়ার রাস্তা দেখাচ্ছি।" else "Starting navigation to $destination."
            )
        } catch (e: Exception) {
            PhoneActionOutcome.Failed(if (isBn) "ম্যাপস চালু করা যায়নি।" else "Could not open navigation.")
        }
    }

    private fun openInstalledApp(appQuery: String, isBn: Boolean): PhoneActionOutcome {
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = try {
            pm.queryIntentActivities(mainIntent, 0)
        } catch (_: Exception) {
            emptyList()
        }
        val installed = resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isEmpty()) return@mapNotNull null
            LaunchableAppEntry(pkg, label)
        }.distinctBy { it.packageName }

        val match = PhoneCommandParser.findBestMatchingApp(appQuery, installed)
            ?: return PhoneActionOutcome.Failed(
                if (isBn) "\"$appQuery\" নামে কোনো অ্যাপ ফোনে খুঁজে পাইনি।"
                else "Could not find an installed app matching \"$appQuery\"."
            )

        val launchIntent = pm.getLaunchIntentForPackage(match.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return PhoneActionOutcome.Failed(
            if (isBn) "${match.appLabel} খোলা যায়নি।" else "Could not launch ${match.appLabel}."
        )
        return try {
            appContext.startActivity(launchIntent)
            PhoneActionOutcome.Executed(
                if (isBn) "${match.appLabel} খোলা হয়েছে।" else "Opened ${match.appLabel}.",
                keepMicClosedBrief = false
            )
        } catch (e: Exception) {
            PhoneActionOutcome.Failed(if (isBn) "${match.appLabel} খুলতে সমস্যা হয়েছে।" else "Error launching ${match.appLabel}.")
        }
    }

    @SuppressLint("MissingPermission")
    private fun queryAllPhoneContacts(): List<ContactEntry> {
        val list = mutableListOf<ContactEntry>()
        try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
                    if (name.isNotEmpty() && num.isNotEmpty()) {
                        list.add(ContactEntry(name, num))
                    }
                }
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun hasPerm(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
    }
}
