package com.example.domain

/**
 * Dynamic, honest registry of every app capability for Jarvis & Maya (v2.31).
 *
 * The registry evaluates live permissions and user toggles before each turn so the
 * model always receives an accurate [APP_CAPABILITIES] block and explicitly explains
 * *why* a capability is unavailable in both English and Bangla.
 */
enum class CapabilityId {
    CALLS,
    ALARMS,
    CALENDAR,
    NAVIGATION,
    OPEN_APPS,
    LOCK_SCREEN,
    MUSIC_LOCAL,
    MUSIC_MEDIA_APPS,
    MUSIC_WEBPAGE,
    MEMORY,
    SEND_MESSAGES,
    VIDEO_DOWNLOAD
}

enum class CapabilityStatus {
    ENABLED,
    PERMISSION_NEEDED,
    NOT_AVAILABLE
}

data class CapabilityItem(
    val id: CapabilityId,
    val status: CapabilityStatus,
    val titleEn: String,
    val titleBn: String,
    val reasonEn: String,
    val reasonBn: String
) {
    fun title(isBangla: Boolean): String = if (isBangla) titleBn else titleEn
    fun reason(isBangla: Boolean): String = if (isBangla) reasonBn else reasonEn
}

data class CapabilityInputs(
    val callPermissionGranted: Boolean = false,
    val callToggleEnabled: Boolean = false,
    val alarmToggleEnabled: Boolean = true,
    val calendarPermissionGranted: Boolean = false,
    val calendarToggleEnabled: Boolean = false,
    val navigationToggleEnabled: Boolean = true,
    val openAppsToggleEnabled: Boolean = true,
    val lockAccessibilityEnabled: Boolean = false,
    val lockToggleEnabled: Boolean = false,
    val musicFolderSelected: Boolean = false,
    val notificationAccessGranted: Boolean = false,
    val savedMusicUrlCount: Int = 0
)

object CapabilityRegistry {

    fun evaluate(inputs: CapabilityInputs): List<CapabilityItem> = listOf(
        CapabilityItem(
            id = CapabilityId.CALLS,
            status = when {
                !inputs.callToggleEnabled -> CapabilityStatus.NOT_AVAILABLE
                !inputs.callPermissionGranted -> CapabilityStatus.PERMISSION_NEEDED
                else -> CapabilityStatus.ENABLED
            },
            titleEn = "Phone Calls",
            titleBn = "ফোন কল",
            reasonEn = when {
                !inputs.callToggleEnabled -> "Phone calling is turned off in Phone Control settings."
                !inputs.callPermissionGranted -> "Calling permission is not granted."
                else -> "Ready to place calls when requested."
            },
            reasonBn = when {
                !inputs.callToggleEnabled -> "ফোন কন্ট্রোল সেটিংসে কল করার অপশন বন্ধ করা আছে।"
                !inputs.callPermissionGranted -> "কল করার অনুমতি দেওয়া নেই।"
                else -> "অনুরোধ করলে কল করতে প্রস্তুত।"
            }
        ),
        CapabilityItem(
            id = CapabilityId.ALARMS,
            status = if (inputs.alarmToggleEnabled) CapabilityStatus.ENABLED else CapabilityStatus.NOT_AVAILABLE,
            titleEn = "Alarms & Timers",
            titleBn = "অ্যালার্ম ও টাইমার",
            reasonEn = if (inputs.alarmToggleEnabled) {
                "Ready to set alarms and timers."
            } else {
                "Alarms and timers are turned off in Phone Control settings."
            },
            reasonBn = if (inputs.alarmToggleEnabled) {
                "অ্যালার্ম ও টাইমার সেট করতে প্রস্তুত।"
            } else {
                "ফোন কন্ট্রোল সেটিংসে অ্যালার্ম ও টাইমার বন্ধ করা আছে।"
            }
        ),
        CapabilityItem(
            id = CapabilityId.CALENDAR,
            status = when {
                !inputs.calendarToggleEnabled -> CapabilityStatus.NOT_AVAILABLE
                !inputs.calendarPermissionGranted -> CapabilityStatus.PERMISSION_NEEDED
                else -> CapabilityStatus.ENABLED
            },
            titleEn = "Calendar Events",
            titleBn = "ক্যালেন্ডার ইভেন্ট",
            reasonEn = when {
                !inputs.calendarToggleEnabled -> "Calendar access is turned off in Phone Control settings."
                !inputs.calendarPermissionGranted -> "Calendar permission is not granted."
                else -> "Ready to read or create calendar events."
            },
            reasonBn = when {
                !inputs.calendarToggleEnabled -> "ফোন কন্ট্রোল সেটিংসে ক্যালেন্ডার অপশন বন্ধ করা আছে।"
                !inputs.calendarPermissionGranted -> "ক্যালেন্ডার ব্যবহারের অনুমতি দেওয়া নেই।"
                else -> "ক্যালেন্ডার ইভেন্ট দেখতে বা তৈরি করতে প্রস্তুত।"
            }
        ),
        CapabilityItem(
            id = CapabilityId.NAVIGATION,
            status = if (inputs.navigationToggleEnabled) CapabilityStatus.ENABLED else CapabilityStatus.NOT_AVAILABLE,
            titleEn = "Navigation",
            titleBn = "নেভিগেশন",
            reasonEn = if (inputs.navigationToggleEnabled) {
                "Ready to open maps and directions."
            } else {
                "Navigation is turned off in Phone Control settings."
            },
            reasonBn = if (inputs.navigationToggleEnabled) {
                "ম্যাপ ও পথনির্দেশ খুলতে প্রস্তুত।"
            } else {
                "ফোন কন্ট্রোল সেটিংসে নেভিগেশন বন্ধ করা আছে।"
            }
        ),
        CapabilityItem(
            id = CapabilityId.OPEN_APPS,
            status = if (inputs.openAppsToggleEnabled) CapabilityStatus.ENABLED else CapabilityStatus.NOT_AVAILABLE,
            titleEn = "Open Apps",
            titleBn = "অ্যাপ খোলা",
            reasonEn = if (inputs.openAppsToggleEnabled) {
                "Ready to launch installed apps by name."
            } else {
                "Opening apps is turned off in Phone Control settings."
            },
            reasonBn = if (inputs.openAppsToggleEnabled) {
                "নাম বলে ইনস্টল করা অ্যাপ খুলতে প্রস্তুত।"
            } else {
                "ফোন কন্ট্রোল সেটিংসে অ্যাপ খোলার অপশন বন্ধ করা আছে।"
            }
        ),
        CapabilityItem(
            id = CapabilityId.LOCK_SCREEN,
            status = when {
                !inputs.lockToggleEnabled -> CapabilityStatus.NOT_AVAILABLE
                !inputs.lockAccessibilityEnabled -> CapabilityStatus.PERMISSION_NEEDED
                else -> CapabilityStatus.ENABLED
            },
            titleEn = "Lock Screen",
            titleBn = "স্ক্রিন লক",
            reasonEn = when {
                !inputs.lockToggleEnabled -> "Lock screen control is turned off in Phone Control settings."
                !inputs.lockAccessibilityEnabled -> "Jarvis Accessibility Service is not enabled."
                else -> "Ready to lock the screen when requested."
            },
            reasonBn = when {
                !inputs.lockToggleEnabled -> "ফোন কন্ট্রোল সেটিংসে স্ক্রিন লক বন্ধ করা আছে।"
                !inputs.lockAccessibilityEnabled -> "Jarvis অ্যাক্সেসিবিলিটি সার্ভিস চালু নেই।"
                else -> "অনুরোধ করলে স্ক্রিন লক করতে প্রস্তুত।"
            }
        ),
        CapabilityItem(
            id = CapabilityId.MUSIC_LOCAL,
            status = if (inputs.musicFolderSelected) CapabilityStatus.ENABLED else CapabilityStatus.PERMISSION_NEEDED,
            titleEn = "Local Music Folder",
            titleBn = "ফোনের লোকাল মিউজিক",
            reasonEn = if (inputs.musicFolderSelected) {
                "Ready to play matching songs from your selected Music folder (no copy)."
            } else {
                "No Music folder has been picked yet in Music settings."
            },
            reasonBn = if (inputs.musicFolderSelected) {
                "বাছাই করা মিউজিক ফোল্ডার থেকে গান বাজাতে প্রস্তুত (কপি ছাড়াই)।"
            } else {
                "মিউজিক সেটিংসে এখনো কোনো মিউজিক ফোল্ডার বাছাই করা হয়নি।"
            }
        ),
        CapabilityItem(
            id = CapabilityId.MUSIC_MEDIA_APPS,
            status = if (inputs.notificationAccessGranted) CapabilityStatus.ENABLED else CapabilityStatus.PERMISSION_NEEDED,
            titleEn = "YouTube Music / Spotify Controls",
            titleBn = "YouTube Music / Spotify নিয়ন্ত্রণ",
            reasonEn = if (inputs.notificationAccessGranted) {
                "Ready to control Play, Pause, and Next via Notification Access."
            } else {
                "Notification Access permission is not granted."
            },
            reasonBn = if (inputs.notificationAccessGranted) {
                "নোটিফিকেশন অ্যাক্সেসের মাধ্যমে প্লে, পজ ও নেক্সট নিয়ন্ত্রণে প্রস্তুত।"
            } else {
                "নোটিফিকেশন অ্যাক্সেসের অনুমতি দেওয়া নেই।"
            }
        ),
        CapabilityItem(
            id = CapabilityId.MUSIC_WEBPAGE,
            status = if (inputs.savedMusicUrlCount > 0) CapabilityStatus.ENABLED else CapabilityStatus.NOT_AVAILABLE,
            titleEn = "Corner Audio-Only Music Webpage",
            titleBn = "কর্নার অডিও-অনলি মিউজিক ওয়েবপেজ",
            reasonEn = if (inputs.savedMusicUrlCount > 0) {
                "Ready to open your saved music link(s) audio-only in the corner window (no download, no background play, no ad skip)."
            } else {
                "No music webpage URL has been added in Music settings yet."
            },
            reasonBn = if (inputs.savedMusicUrlCount > 0) {
                "সেভ করা লিংক কর্নার উইন্ডোতে শুধু অডিও হিসেবে খুলতে প্রস্তুত (ডাউনলোড, ব্যাকগ্রাউন্ড প্লে ও বিজ্ঞাপন স্কিপ নেই)।"
            } else {
                "মিউজিক সেটিংসে এখনো কোনো মিউজিক ওয়েবপেজ লিংক যোগ করা হয়নি।"
            }
        ),
        CapabilityItem(
            id = CapabilityId.MEMORY,
            status = CapabilityStatus.ENABLED,
            titleEn = "Local Memory",
            titleBn = "লোকাল মেমোরি",
            reasonEn = "Ready to remember and recall your saved preferences privately on-device.",
            reasonBn = "আপনার পছন্দ ও তথ্য নিরাপদে ফোনে সংরক্ষণ ও মনে রাখতে প্রস্তুত।"
        ),
        CapabilityItem(
            id = CapabilityId.SEND_MESSAGES,
            status = CapabilityStatus.NOT_AVAILABLE,
            titleEn = "Send Messages (SMS / WhatsApp)",
            titleBn = "মেসেজ পাঠানো (SMS / WhatsApp)",
            reasonEn = "Sending messages is not supported in this version of Jarvis.",
            reasonBn = "Jarvis-এর এই সংস্করণে সরাসরি মেসেজ পাঠানোর সুবিধা নেই।"
        ),
        CapabilityItem(
            id = CapabilityId.VIDEO_DOWNLOAD,
            status = CapabilityStatus.NOT_AVAILABLE,
            titleEn = "Video / Audio Download",
            titleBn = "ভিডিও / অডিও ডাউনলোড",
            reasonEn = "Downloading videos or audio from YouTube or websites is disabled by policy.",
            reasonBn = "নীতির কারণে ইউটিউব বা ওয়েবসাইট থেকে ভিডিও বা অডিও ডাউনলোড বন্ধ রাখা হয়েছে।"
        )
    )

    /**
     * Compact, unambiguous prompt block injected before every turn so the model never
     * claims to have performed a disabled/unsupported action and always states why.
     */
    fun formatPromptBlock(items: List<CapabilityItem>, isBangla: Boolean): String {
        val header = if (isBangla) {
            "[APP_CAPABILITIES]\nনিচের তালিকা অনুযায়ী কেবল ENABLED কাজগুলো করো। কোনো কাজ PERMISSION_NEEDED বা NOT_AVAILABLE হলে কখনোই বলবে না যে করে ফেলেছ — স্পষ্ট করে কারণ বলো (যেমন কল বন্ধ থাকলে: \"কল করার অনুমতি দেওয়া নেই।\")।"
        } else {
            "[APP_CAPABILITIES]\nOnly perform actions marked ENABLED below. If an action is PERMISSION_NEEDED or NOT_AVAILABLE, never pretend you did it — explicitly state why (for example, when calling permission is off: \"Calling permission is not granted.\")."
        }
        val lines = items.joinToString("\n") { item ->
            "- ${item.id.name}: ${item.status.name} — ${item.reason(isBangla)}"
        }
        return "$header\n$lines\n[/APP_CAPABILITIES]"
    }
}
