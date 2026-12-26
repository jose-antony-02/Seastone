package com.joseantony.seastone.data

import android.content.Context
import android.content.SharedPreferences
import com.joseantony.seastone.data.models.DailyStats
import com.joseantony.seastone.data.models.BlockedAttempt
import com.joseantony.seastone.focus.FocusLog
import com.joseantony.seastone.focus.FocusState
import com.joseantony.seastone.focus.Seals
import android.util.Log
import java.util.*

class AppDatabase private constructor(private val context: Context) : FocusLog {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "SeastoneDatabase"
        private const val KEY_BLOCKED_APPS = "blocked_apps"
        private const val KEY_ALLOWED_APPS = "allowed_apps"
        private const val KEY_STATS_PREFIX = "stats_"
        private const val KEY_ATTEMPTS_PREFIX = "attempts_"
        private const val KEY_TOTAL_BLOCKED_ATTEMPTS = "total_blocked_attempts"
        private const val KEY_TOTAL_FOCUS_TIME = "total_focus_time_minutes"
        private const val KEY_CURRENT_SESSION_START = "current_session_start"

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: AppDatabase(context.applicationContext).also { instance = it }
            }
        }
    }

    // Default allowed apps - these are NEVER blocked. Camera, contacts and phone
    // stay for safety. Settings stays so that Wi-Fi, accessibility and emergency
    // settings cannot be locked away; "Protect Seastone" covers its own pages.
    // The Google app is not here: it is a news feed and can be chosen.
    val defaultAllowedApps = setOf(
        "com.android.camera",
        "com.android.camera2",
        "com.google.android.camera",
        "com.samsung.android.camera",
        "com.sec.android.app.camera",
        "com.android.dialer",
        "com.android.contacts",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.joseantony.seastone",
        "com.android.systemui",
        "com.android.launcher",
        "com.google.android.apps.nexuslauncher",
        "com.microsoft.launcher",
        "com.teslacoilsw.launcher",
        "com.actionlauncher.playstore",
        "com.google.android.inputmethod.latin",
        "com.android.inputmethod.latin",
        "com.android.settings",
        "com.android.phone",
        "com.samsung.android.dialer"
    )

    fun getBlockedApps(): Set<String> {
        return prefs.getStringSet(KEY_BLOCKED_APPS, emptySet()) ?: emptySet()
    }

    /**
     * The one place the block list is written. While anything is locked (also
     * during an emergency override) apps can be added but not removed, and a
     * sealed app can never be removed.
     */
    fun setBlockedApps(apps: Set<String>) {
        val current = getBlockedApps()
        val kept = apps + if (canRemoveApps()) current.filter(::isSealed) else current
        prefs.edit().putStringSet(KEY_BLOCKED_APPS, kept).apply()
    }

    fun canRemoveApps(): Boolean = !FocusState.get(context).isAnyLockActive()

    private fun isSealed(packageName: String): Boolean = try {
        Seals.get(context).plan(packageName).sealed
    } catch (e: RuntimeException) {
        Log.e("AppDatabase", "Could not read a seal", e)
        false
    }

    fun addBlockedApp(packageName: String) = setBlockedApps(getBlockedApps() + packageName)

    fun removeBlockedApp(packageName: String) = setBlockedApps(getBlockedApps() - packageName)

    fun getAllowedApps(): Set<String> {
        return prefs.getStringSet(KEY_ALLOWED_APPS, defaultAllowedApps) ?: defaultAllowedApps
    }

    fun setAllowedApps(apps: Set<String>) {
        prefs.edit().putStringSet(KEY_ALLOWED_APPS, apps).apply()
    }

    fun isAppBlocked(packageName: String): Boolean {
        val blocked = getBlockedApps()
        val allowed = getAllowedApps()

        return when {
            allowed.contains(packageName) -> false  // Never block allowed apps
            blocked.contains(packageName) -> true   // Block explicitly blocked apps
            else -> false  // Don't block by default (only block if user explicitly selected it)
        }
    }

    // Statistics
    fun recordBlockedAttempt(packageName: String, appName: String) {
        val today = getTodayKey()
        val attempts = getBlockedAttemptsForDate(today).toMutableList()
        // Read the count first: it falls back to the size of this very list.
        val stats = getDailyStats(today)
        attempts.add(BlockedAttempt(
            timestamp = System.currentTimeMillis(),
            packageName = packageName,
            appName = appName
        ))
        saveBlockedAttemptsForDate(today, attempts)
        stats.blockedAttempts++
        saveDailyStats(stats)

        // Update total
        val total = prefs.getInt(KEY_TOTAL_BLOCKED_ATTEMPTS, 0) + 1
        prefs.edit().putInt(KEY_TOTAL_BLOCKED_ATTEMPTS, total).apply()
    }

    /** A "Never mind" on the pause screen, kept for the weekly view. */
    fun recordNeverMind() {
        val stats = getDailyStats()
        stats.neverMinds++
        saveDailyStats(stats)
    }

    /** Counts a night once, on the day it ends. */
    fun recordNight(endsAt: Long) {
        val stats = getDailyStats(getDateKey(Calendar.getInstance().apply { timeInMillis = endsAt }))
        if (stats.nightSealed) return
        stats.nightSealed = true
        saveDailyStats(stats)
    }

    fun getBlockedAttemptsForDate(dateKey: String): List<BlockedAttempt> {
        val json = prefs.getString(KEY_ATTEMPTS_PREFIX + dateKey, null) ?: return emptyList()
        return BlockedAttempt.fromJsonList(json)
    }

    private fun saveBlockedAttemptsForDate(dateKey: String, attempts: List<BlockedAttempt>) {
        prefs.edit().putString(KEY_ATTEMPTS_PREFIX + dateKey, BlockedAttempt.toJsonList(attempts)).apply()
    }

    fun getDailyStats(dateKey: String = getTodayKey()): DailyStats {
        val json = prefs.getString(KEY_STATS_PREFIX + dateKey, null)
        val stats = if (json != null) DailyStats.fromJson(json) else DailyStats(dateKey = dateKey)
        // Version 1.1 listed each attempt but never counted it here.
        stats.blockedAttempts = maxOf(stats.blockedAttempts, getBlockedAttemptsForDate(dateKey).size)
        return stats
    }

    fun saveDailyStats(stats: DailyStats) {
        prefs.edit().putString(KEY_STATS_PREFIX + stats.dateKey, stats.toJson()).apply()
    }

    /** Adds the time between [from] and [to], split at each midnight. */
    private fun addFocusTime(from: Long, to: Long) {
        var segmentStart = from
        var counted = 0L
        while (segmentStart < to) {
            val day = Calendar.getInstance().apply { timeInMillis = segmentStart }
            val midnight = (day.clone() as Calendar).apply {
                add(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val segmentEnd = minOf(midnight, to)
            // Count whole minutes from the start so none are lost at midnight.
            val minutes = (segmentEnd - from) / 60000 - counted
            counted += minutes
            val stats = getDailyStats(getDateKey(day))
            stats.focusTimeMinutes += minutes.toInt()
            saveDailyStats(stats)
            segmentStart = segmentEnd
        }
        val total = prefs.getLong(KEY_TOTAL_FOCUS_TIME, 0) + counted
        prefs.edit().putLong(KEY_TOTAL_FOCUS_TIME, total).apply()
    }

    fun getWeeklyStats(): List<DailyStats> {
        val calendar = Calendar.getInstance()
        val stats = mutableListOf<DailyStats>()

        for (i in 0..6) {
            val dateKey = getDateKey(calendar)
            stats.add(getDailyStats(dateKey))
            calendar.add(Calendar.DAY_OF_YEAR, -1)
        }

        return stats.reversed()
    }

    fun getTotalBlockedAttempts(): Int {
        return prefs.getInt(KEY_TOTAL_BLOCKED_ATTEMPTS, 0)
    }

    fun getTotalFocusTimeMinutes(): Long {
        return prefs.getLong(KEY_TOTAL_FOCUS_TIME, 0)
    }

    override fun isOpen(): Boolean = prefs.getLong(KEY_CURRENT_SESSION_START, 0) > 0

    override fun begin(at: Long) {
        prefs.edit().putLong(KEY_CURRENT_SESSION_START, at).apply()
    }

    override fun end(at: Long) {
        val startTime = prefs.getLong(KEY_CURRENT_SESSION_START, 0)
        if (startTime <= 0) return
        addFocusTime(startTime, at)
        prefs.edit().remove(KEY_CURRENT_SESSION_START).apply()
    }

    override fun discard() {
        prefs.edit().remove(KEY_CURRENT_SESSION_START).apply()
    }

    private fun getTodayKey(): String {
        return getDateKey(Calendar.getInstance())
    }

    private fun getDateKey(calendar: Calendar): String {
        return "${calendar.get(Calendar.YEAR)}-${calendar.get(Calendar.MONTH) + 1}-${calendar.get(Calendar.DAY_OF_MONTH)}"
    }
}
