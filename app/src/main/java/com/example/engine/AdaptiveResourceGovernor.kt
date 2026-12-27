package com.example.engine

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class ResourceTier(val label: String) {
    CONSERVATIVE("Eco"),
    BALANCED("Balanced"),
    PERFORMANCE("Performance"),
    TURBO("Turbo"),
}

enum class ResourcePolicy(val id: String, val label: String) {
    AUTO("auto", "Smart Auto"),
    ECO("eco", "Save Power"),
    BOOST("boost", "Max Boost");

    companion object {
        fun fromId(id: String): ResourcePolicy = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

data class AdaptiveResourceProfile(
    val tier: ResourceTier = ResourceTier.BALANCED,
    val policy: ResourcePolicy = ResourcePolicy.AUTO,
    val scrapeParallelism: Int = 2,
    val taggingConcurrency: Int = 1,
    val taggingYieldMs: Long = 250L,
    val scannerYieldInterval: Int = 20,
    val readerChapterCacheLimit: Int = 12,
    val freeRamMb: Long = 0L,
    val totalRamMb: Long = 0L,
    val cpuCores: Int = 4,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val isPowerSave: Boolean = false,
    val isThermallyThrottled: Boolean = false,
    val isLowMemory: Boolean = false,
    val isReaderActive: Boolean = false,
    val isTtsActive: Boolean = false,
    val reasonSummary: String = "Balanced · Ready",
)

/**
 * Dynamically evaluates real device hardware headroom (free RAM, low-RAM flags,
 * OS trim pressure, CPU core count, battery level/charging, power-saver, thermal status)
 * and active app foreground usage (Reader/TTS active vs idle) so background workers scale up
 * when resources are plentiful and throttle cleanly when resources are constrained.
 */
object AdaptiveResourceGovernor {
    private const val EVAL_CACHE_TTL_MS = 750L
    private const val TRIM_PRESSURE_DECAY_MS = 90_000L
    private val BATTERY_CHANGED_FILTER = IntentFilter(Intent.ACTION_BATTERY_CHANGED)

    @Volatile
    private var readerActive: Boolean = false

    @Volatile
    private var ttsActive: Boolean = false

    @Volatile
    private var userPolicy: ResourcePolicy = ResourcePolicy.AUTO

    @Volatile
    private var lastTrimLevel: Int = 0

    @Volatile
    private var lastTrimAtMs: Long = 0L

    @Volatile
    private var lastEvalAtMs: Long = 0L

    @Volatile
    private var cachedProfile: AdaptiveResourceProfile = AdaptiveResourceProfile()

    private val _profileFlow = MutableStateFlow(AdaptiveResourceProfile())
    val profileFlow: StateFlow<AdaptiveResourceProfile> = _profileFlow.asStateFlow()

    private val _trimEpoch = MutableStateFlow(0)
    val trimEpoch: StateFlow<Int> = _trimEpoch.asStateFlow()

    fun setReaderActive(active: Boolean) {
        if (readerActive != active) {
            readerActive = active
            lastEvalAtMs = 0L
        }
    }

    fun setTtsActive(active: Boolean) {
        if (ttsActive != active) {
            ttsActive = active
            lastEvalAtMs = 0L
        }
    }

    fun setUserPolicy(policyId: String) {
        val next = ResourcePolicy.fromId(policyId)
        if (userPolicy != next) {
            userPolicy = next
            lastEvalAtMs = 0L
        }
    }

    fun reportMemoryTrim(level: Int) {
        lastTrimLevel = level
        lastTrimAtMs = System.currentTimeMillis()
        lastEvalAtMs = 0L
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            _trimEpoch.value = _trimEpoch.value + 1
        }
    }

    fun evaluate(context: Context, forceRefresh: Boolean = false): AdaptiveResourceProfile {
        val now = System.currentTimeMillis()
        if (!forceRefresh && (now - lastEvalAtMs) < EVAL_CACHE_TTL_MS) {
            return cachedProfile
        }

        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager

        val memInfo = ActivityManager.MemoryInfo()
        val hasMemInfo = runCatching { am?.getMemoryInfo(memInfo) }.isSuccess
        val availBytes = if (hasMemInfo) memInfo.availMem else Runtime.getRuntime().freeMemory()
        val totalBytes = if (hasMemInfo) memInfo.totalMem else Runtime.getRuntime().maxMemory()
        val freeRamMb = (availBytes / (1024L * 1024L)).coerceAtLeast(0L)
        val totalRamMb = (totalBytes / (1024L * 1024L)).coerceAtLeast(1L)
        val freeRatio = availBytes.toFloat() / totalBytes.toFloat().coerceAtLeast(1f)
        val isLowRamDevice = am?.isLowRamDevice == true
        val osLowMemory = hasMemInfo && memInfo.lowMemory

        val isPowerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
        val thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE }
                .getOrDefault(PowerManager.THERMAL_STATUS_NONE)
        } else {
            PowerManager.THERMAL_STATUS_NONE
        }
        val isThermallyThrottled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
        val isThermallySevere = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE

        val batteryIntent = runCatching {
            appCtx.registerReceiver(null, BATTERY_CHANGED_FILTER)
        }.getOrNull()
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 100

        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val recentTrimPressure = (now - lastTrimAtMs) < TRIM_PRESSURE_DECAY_MS &&
            lastTrimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE

        val policy = userPolicy
        val inReader = readerActive
        val inTts = ttsActive

        val tier = when {
            // Hard safety brakes always override Boost when OS/hardware signals critical strain
            osLowMemory || isThermallySevere -> ResourceTier.CONSERVATIVE
            policy == ResourcePolicy.ECO -> ResourceTier.CONSERVATIVE
            policy == ResourcePolicy.BOOST -> {
                if (isThermallyThrottled || recentTrimPressure || freeRamMb < 450L) {
                    ResourceTier.PERFORMANCE
                } else {
                    ResourceTier.TURBO
                }
            }
            // Smart Auto decisions
            isLowRamDevice || isPowerSave || isThermallyThrottled || recentTrimPressure ||
                (!isCharging && batteryPct <= 18) || freeRamMb < 550L || freeRatio < 0.14f ->
                ResourceTier.CONSERVATIVE
            inReader || inTts -> {
                // Keep foreground UI & audio latency priority when user is reading
                if (freeRamMb >= 1400L && cores >= 6 && !isPowerSave) ResourceTier.BALANCED
                else ResourceTier.CONSERVATIVE
            }
            isCharging && freeRamMb >= 1600L && cores >= 6 && !isPowerSave -> ResourceTier.TURBO
            freeRamMb >= 1100L && cores >= 4 && (isCharging || batteryPct >= 35) -> ResourceTier.PERFORMANCE
            else -> ResourceTier.BALANCED
        }

        val maxParallelFromCores = (cores / 2).coerceIn(1, 5)
        val scrapeParallelism = when (tier) {
            ResourceTier.CONSERVATIVE -> 1
            ResourceTier.BALANCED -> 2.coerceAtMost(maxParallelFromCores.coerceAtLeast(2))
            ResourceTier.PERFORMANCE -> 3.coerceAtMost(maxParallelFromCores.coerceAtLeast(3))
            ResourceTier.TURBO -> 5.coerceAtMost((cores - 1).coerceIn(3, 5))
        }
        val taggingConcurrency = when (tier) {
            ResourceTier.CONSERVATIVE -> 1
            ResourceTier.BALANCED -> 1
            ResourceTier.PERFORMANCE -> 2.coerceAtMost(maxParallelFromCores.coerceAtLeast(2))
            ResourceTier.TURBO -> 3.coerceAtMost(maxParallelFromCores.coerceAtLeast(2))
        }
        val taggingYieldMs = when (tier) {
            ResourceTier.CONSERVATIVE -> if (inReader || osLowMemory) 700L else 450L
            ResourceTier.BALANCED -> if (inReader) 350L else 200L
            ResourceTier.PERFORMANCE -> 90L
            ResourceTier.TURBO -> 25L
        }
        val scannerYieldInterval = when (tier) {
            ResourceTier.CONSERVATIVE -> 8
            ResourceTier.BALANCED -> 18
            ResourceTier.PERFORMANCE -> 32
            ResourceTier.TURBO -> 48
        }
        val readerChapterCacheLimit = when {
            osLowMemory || recentTrimPressure -> 6
            tier == ResourceTier.CONSERVATIVE -> 8
            tier == ResourceTier.BALANCED -> 12
            tier == ResourceTier.PERFORMANCE -> 18
            else -> 24
        }

        val reasons = buildList {
            if (osLowMemory) add("Low RAM")
            else if (recentTrimPressure) add("Memory Trim")
            if (isThermallyThrottled) add("Warm Device")
            if (isPowerSave) add("Battery Saver")
            if (inReader) add("Reader Active")
            if (inTts) add("TTS Active")
            if (isCharging) add("Charging")
            else add("$batteryPct% Bat")
            if (freeRamMb > 0L) add("${freeRamMb}MB Free")
        }

        val profile = AdaptiveResourceProfile(
            tier = tier,
            policy = policy,
            scrapeParallelism = scrapeParallelism,
            taggingConcurrency = taggingConcurrency,
            taggingYieldMs = taggingYieldMs,
            scannerYieldInterval = scannerYieldInterval,
            readerChapterCacheLimit = readerChapterCacheLimit,
            freeRamMb = freeRamMb,
            totalRamMb = totalRamMb,
            cpuCores = cores,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            isPowerSave = isPowerSave,
            isThermallyThrottled = isThermallyThrottled,
            isLowMemory = osLowMemory || recentTrimPressure,
            isReaderActive = inReader,
            isTtsActive = inTts,
            reasonSummary = "${tier.label} · ${reasons.take(3).joinToString(" · ")}"
        )

        val prev = cachedProfile
        cachedProfile = profile
        lastEvalAtMs = now
        if (prev != profile) {
            _profileFlow.value = profile
        }
        return profile
    }
}

/**
 * Dynamic concurrency limiter that re-evaluates [AdaptiveResourceGovernor] before admitting
 * the next queued job, letting long-running batches scale up when charging/idle or throttle
 * down automatically if the user starts reading or memory/thermals tighten.
 */
class AdaptiveConcurrencyGate(private val context: Context) {
    private val mutex = Mutex()
    private var activeCount = 0

    suspend fun <T> withAdaptivePermit(
        limitSelector: (AdaptiveResourceProfile) -> Int,
        block: suspend () -> T,
    ): T {
        while (true) {
            val profile = AdaptiveResourceGovernor.evaluate(context)
            val limit = limitSelector(profile).coerceAtLeast(1)
            val acquired = mutex.withLock {
                if (activeCount < limit) {
                    activeCount++
                    true
                } else {
                    false
                }
            }
            if (acquired) break
            delay(160L)
        }
        return try {
            block()
        } finally {
            mutex.withLock {
                if (activeCount > 0) activeCount--
            }
        }
    }
}
