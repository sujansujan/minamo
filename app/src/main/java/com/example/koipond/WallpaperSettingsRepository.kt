package com.example.koipond

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Properties

enum class ThemeMode(val id: Int, val label: String) {
    SOLAR(3, "solar"),
    SYSTEM(0, "system"),
    LIGHT(1, "light"),
    DARK(2, "dark");

    companion object {
        fun fromId(id: Int): ThemeMode = entries.firstOrNull { it.id == id } ?: SOLAR
    }
}

enum class SceneBiome(val id: Int, val label: String) {
    OCEAN(0, "ocean"),
    ZEN_POND(1, "pond"),
    AQUARIUM(2, "aquarium"),
    VIVARIUM(3, "vivarium");

    companion object {
        fun fromId(id: Int): SceneBiome = entries.firstOrNull { it.id == id } ?: OCEAN
    }
}

enum class PaletteFamily(val id: Int, val label: String) {
    LAGOON(0, "lagoon"),
    EMBER(1, "ember"),
    MOSS(2, "moss"),
    AMOLED(3, "amoled");

    companion object {
        fun fromId(id: Int): PaletteFamily = entries.firstOrNull { it.id == id } ?: LAGOON
    }
}

enum class TimeCycleMode(val id: Int, val label: String) {
    AUTO_REALTIME(0, "clock"),
    DAWN(1, "dawn"),
    NOON(2, "noon"),
    DUSK(3, "dusk"),
    NIGHT(4, "night");

    companion object {
        fun fromId(id: Int): TimeCycleMode = entries.firstOrNull { it.id == id } ?: AUTO_REALTIME
    }
}

enum class WeatherMode(val id: Int, val label: String) {
    AUTO(0, "auto"),
    CLEAR(1, "clear"),
    RAIN(2, "rain"),
    SNOW(3, "snow"),
    AURORA(4, "aurora");

    companion object {
        fun fromId(id: Int): WeatherMode = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class HuntMode(val id: Int, val label: String, val catchChance: Float) {
    OFF(3, "off", 0.0f),
    HARMLESS(2, "harmless", 0.0f),
    NATURAL(0, "natural", 0.42f),
    FIERCE(1, "fierce", 0.78f);

    val isEnabled: Boolean get() = this != OFF

    companion object {
        fun fromId(id: Int): HuntMode = entries.firstOrNull { it.id == id } ?: NATURAL
    }
}

enum class GridDensity(val id: Int, val label: String, val targetCols: Int) {
    COZY(0, "68c", 68),
    BALANCED(1, "82c", 82),
    DENSE(2, "96c", 96);

    companion object {
        fun fromId(id: Int): GridDensity = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

/**
 * Unified performance & battery profile (exact VSync-divisor pacing for 60Hz/120Hz panels):
 * - ECO: 20fps cap (1:3 / 1:6 VSync), reduced ambient particles, tilt sensor off
 * - BALANCED: adaptive 30fps calm / 60fps active, auto-drops to 20fps under Battery Saver / <15% / thermal warm
 * - SMOOTH: steady 60fps GPU-accelerated, safely throttles under thermal/low-battery
 */
enum class PerformanceMode(val id: Int, val label: String, val maxFps: Int) {
    ECO(1, "eco", 20),
    BALANCED(0, "balanced", 60),
    SMOOTH(2, "smooth", 60);

    companion object {
        fun fromId(id: Int): PerformanceMode = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

data class WallpaperConfig(
    val sceneBiome: SceneBiome = SceneBiome.OCEAN,
    val themeMode: ThemeMode = ThemeMode.SOLAR,
    val paletteFamily: PaletteFamily = PaletteFamily.LAGOON,
    val timeCycleMode: TimeCycleMode = TimeCycleMode.AUTO_REALTIME,
    val weatherMode: WeatherMode = WeatherMode.AUTO,
    val waterlinePercent: Int = 36,
    val heroFishCount: Int = 6,
    val waterClarity: Float = 0.85f,
    val gridDensity: GridDensity = GridDensity.BALANCED,
    val performanceMode: PerformanceMode = PerformanceMode.BALANCED,
    val enableGyro: Boolean = true,
    val enableBatteryLantern: Boolean = true,
    val huntMode: HuntMode = HuntMode.NATURAL,
    val enableBottomFeeders: Boolean = true,
    val enableCatVisitor: Boolean = true,
    val calmIconMode: Boolean = false
)

class WallpaperSettingsRepository(context: Context) {

    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val ipcConfigFile = File(appContext.filesDir, "minamo_ipc_config.properties")
    private val ipcTelemetryFile = File(appContext.filesDir, "minamo_ipc_telemetry.properties")

    private fun readPropertiesSafe(file: File): Properties? {
        if (!file.exists()) return null
        return try {
            Properties().also { props ->
                FileInputStream(file).use { fis -> props.load(fis) }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun writePropertiesAtomic(file: File, props: Properties) {
        try {
            val tmp = File(file.parentFile, file.name + ".tmp")
            FileOutputStream(tmp).use { fos -> props.store(fos, null) }
            if (!tmp.renameTo(file)) {
                FileOutputStream(file).use { fos -> props.store(fos, null) }
                tmp.delete()
            }
        } catch (_: Throwable) {}
    }

    private fun notifyWallpaperProcess() {
        try {
            val intent = Intent(ACTION_CONFIG_CHANGED).setPackage(appContext.packageName)
            appContext.sendBroadcast(intent)
        } catch (_: Throwable) {}
    }

    private fun writeIpcConfig(config: WallpaperConfig, quickTileSeq: Int) {
        val props = Properties()
        props.setProperty(KEY_SCENE_BIOME, config.sceneBiome.id.toString())
        props.setProperty(KEY_THEME_MODE, config.themeMode.id.toString())
        props.setProperty(KEY_PALETTE_FAMILY, config.paletteFamily.id.toString())
        props.setProperty(KEY_TIME_CYCLE, config.timeCycleMode.id.toString())
        props.setProperty(KEY_WEATHER_MODE, config.weatherMode.id.toString())
        props.setProperty(KEY_WATERLINE_PCT, config.waterlinePercent.coerceIn(25, 65).toString())
        props.setProperty(KEY_FISH_COUNT, config.heroFishCount.coerceIn(2, 9).toString())
        props.setProperty(KEY_WATER_CLARITY, config.waterClarity.coerceIn(0.35f, 1.0f).toString())
        props.setProperty(KEY_GRID_DENSITY, config.gridDensity.id.toString())
        props.setProperty(KEY_PERFORMANCE_MODE, config.performanceMode.id.toString())
        props.setProperty(KEY_ENABLE_GYRO, config.enableGyro.toString())
        props.setProperty(KEY_BATTERY_LANTERN, config.enableBatteryLantern.toString())
        props.setProperty(KEY_HUNT_MODE, config.huntMode.id.toString())
        props.setProperty(KEY_ENABLE_BOTTOM_FEEDERS, config.enableBottomFeeders.toString())
        props.setProperty(KEY_ENABLE_CAT_VISITOR, config.enableCatVisitor.toString())
        props.setProperty(KEY_CALM_ICON_MODE, config.calmIconMode.toString())
        props.setProperty(KEY_QUICK_TILE_SEQ, quickTileSeq.toString())
        writePropertiesAtomic(ipcConfigFile, props)
    }

    /**
     * Reads the freshest config directly from disk (safe across `:wallpaper` and main UI processes).
     * Falls back seamlessly to SharedPreferences on first run after upgrading.
     */
    fun loadConfigFromDisk(): WallpaperConfig {
        val props = readPropertiesSafe(ipcConfigFile) ?: return loadConfig()
        fun intProp(k: String, def: Int): Int = props.getProperty(k)?.toIntOrNull() ?: def
        fun floatProp(k: String, def: Float): Float = props.getProperty(k)?.toFloatOrNull() ?: def
        fun boolProp(k: String, def: Boolean): Boolean = props.getProperty(k)?.toBooleanStrictOrNull() ?: def
        return WallpaperConfig(
            sceneBiome = SceneBiome.fromId(intProp(KEY_SCENE_BIOME, SceneBiome.OCEAN.id)),
            themeMode = ThemeMode.fromId(intProp(KEY_THEME_MODE, ThemeMode.SOLAR.id)),
            paletteFamily = PaletteFamily.fromId(intProp(KEY_PALETTE_FAMILY, PaletteFamily.LAGOON.id)),
            timeCycleMode = TimeCycleMode.fromId(intProp(KEY_TIME_CYCLE, TimeCycleMode.AUTO_REALTIME.id)),
            weatherMode = WeatherMode.fromId(intProp(KEY_WEATHER_MODE, WeatherMode.AUTO.id)),
            waterlinePercent = intProp(KEY_WATERLINE_PCT, 36).coerceIn(25, 65),
            heroFishCount = intProp(KEY_FISH_COUNT, 6).coerceIn(2, 9),
            waterClarity = floatProp(KEY_WATER_CLARITY, 0.85f).coerceIn(0.35f, 1.0f),
            gridDensity = GridDensity.fromId(intProp(KEY_GRID_DENSITY, GridDensity.BALANCED.id)),
            performanceMode = PerformanceMode.fromId(intProp(KEY_PERFORMANCE_MODE, PerformanceMode.BALANCED.id)),
            enableGyro = boolProp(KEY_ENABLE_GYRO, true),
            enableBatteryLantern = boolProp(KEY_BATTERY_LANTERN, true),
            huntMode = HuntMode.fromId(intProp(KEY_HUNT_MODE, HuntMode.NATURAL.id)),
            enableBottomFeeders = boolProp(KEY_ENABLE_BOTTOM_FEEDERS, true),
            enableCatVisitor = boolProp(KEY_ENABLE_CAT_VISITOR, true),
            calmIconMode = boolProp(KEY_CALM_ICON_MODE, false)
        )
    }

    fun getQuickTileCommandSeqFromDisk(): Int {
        val props = readPropertiesSafe(ipcConfigFile)
        return props?.getProperty(KEY_QUICK_TILE_SEQ)?.toIntOrNull() ?: prefs.getInt(KEY_QUICK_TILE_SEQ, 0)
    }

    fun loadConfig(): WallpaperConfig {
        val rawHunt = HuntMode.fromId(prefs.getInt(KEY_HUNT_MODE, HuntMode.NATURAL.id))
        val migratedHunt = if (prefs.contains(KEY_LEGACY_ENABLE_PREDATORS) &&
            !prefs.getBoolean(KEY_LEGACY_ENABLE_PREDATORS, true) &&
            rawHunt != HuntMode.OFF
        ) {
            HuntMode.OFF
        } else {
            rawHunt
        }

        val perfMode = if (prefs.contains(KEY_PERFORMANCE_MODE)) {
            PerformanceMode.fromId(prefs.getInt(KEY_PERFORMANCE_MODE, PerformanceMode.BALANCED.id))
        } else {
            val legacyEco = prefs.getInt(KEY_LEGACY_POWER_SAVE_MODE, 0) == 1
            val legacyFps = prefs.getInt(KEY_LEGACY_TARGET_FPS, 30)
            when {
                legacyEco -> PerformanceMode.ECO
                legacyFps >= 60 -> PerformanceMode.SMOOTH
                else -> PerformanceMode.BALANCED
            }
        }

        return WallpaperConfig(
            sceneBiome = SceneBiome.fromId(prefs.getInt(KEY_SCENE_BIOME, SceneBiome.OCEAN.id)),
            themeMode = ThemeMode.fromId(prefs.getInt(KEY_THEME_MODE, ThemeMode.SOLAR.id)),
            paletteFamily = PaletteFamily.fromId(prefs.getInt(KEY_PALETTE_FAMILY, PaletteFamily.LAGOON.id)),
            timeCycleMode = TimeCycleMode.fromId(prefs.getInt(KEY_TIME_CYCLE, TimeCycleMode.AUTO_REALTIME.id)),
            weatherMode = WeatherMode.fromId(prefs.getInt(KEY_WEATHER_MODE, WeatherMode.AUTO.id)),
            waterlinePercent = prefs.getInt(KEY_WATERLINE_PCT, 36).coerceIn(25, 65),
            heroFishCount = prefs.getInt(KEY_FISH_COUNT, 6).coerceIn(2, 9),
            waterClarity = prefs.getFloat(KEY_WATER_CLARITY, 0.85f).coerceIn(0.35f, 1.0f),
            gridDensity = GridDensity.fromId(prefs.getInt(KEY_GRID_DENSITY, GridDensity.BALANCED.id)),
            performanceMode = perfMode,
            enableGyro = prefs.getBoolean(KEY_ENABLE_GYRO, true),
            enableBatteryLantern = prefs.getBoolean(KEY_BATTERY_LANTERN, true),
            huntMode = migratedHunt,
            enableBottomFeeders = prefs.getBoolean(KEY_ENABLE_BOTTOM_FEEDERS, true),
            enableCatVisitor = prefs.getBoolean(KEY_ENABLE_CAT_VISITOR, true),
            calmIconMode = prefs.getBoolean(KEY_CALM_ICON_MODE, false)
        )
    }

    fun saveConfig(config: WallpaperConfig) {
        val p = scenePrefix(config.sceneBiome)
        prefs.edit()
            .putInt(KEY_SCENE_BIOME, config.sceneBiome.id)
            .putInt(KEY_THEME_MODE, config.themeMode.id)
            .putInt(KEY_PALETTE_FAMILY, config.paletteFamily.id)
            .putInt(KEY_TIME_CYCLE, config.timeCycleMode.id)
            .putInt(KEY_WEATHER_MODE, config.weatherMode.id)
            .putInt(KEY_WATERLINE_PCT, config.waterlinePercent.coerceIn(25, 65))
            .putInt(KEY_FISH_COUNT, config.heroFishCount.coerceIn(2, 9))
            .putFloat(KEY_WATER_CLARITY, config.waterClarity.coerceIn(0.35f, 1.0f))
            .putInt(KEY_GRID_DENSITY, config.gridDensity.id)
            .putInt(KEY_PERFORMANCE_MODE, config.performanceMode.id)
            .putBoolean(KEY_ENABLE_GYRO, config.enableGyro)
            .putBoolean(KEY_BATTERY_LANTERN, config.enableBatteryLantern)
            .putInt(KEY_HUNT_MODE, config.huntMode.id)
            .putBoolean(KEY_ENABLE_BOTTOM_FEEDERS, config.enableBottomFeeders)
            .putBoolean(KEY_ENABLE_CAT_VISITOR, config.enableCatVisitor)
            .putBoolean(KEY_CALM_ICON_MODE, config.calmIconMode)
            // Persist per-scene visual & ecosystem profile so switching worlds never overwrites another scene!
            .putBoolean(p + "saved", true)
            .putInt(p + KEY_PALETTE_FAMILY, config.paletteFamily.id)
            .putInt(p + KEY_WEATHER_MODE, config.weatherMode.id)
            .putInt(p + KEY_WATERLINE_PCT, config.waterlinePercent.coerceIn(25, 65))
            .putInt(p + KEY_FISH_COUNT, config.heroFishCount.coerceIn(2, 9))
            .putFloat(p + KEY_WATER_CLARITY, config.waterClarity.coerceIn(0.35f, 1.0f))
            .putBoolean(p + KEY_BATTERY_LANTERN, config.enableBatteryLantern)
            .putInt(p + KEY_HUNT_MODE, config.huntMode.id)
            .putBoolean(p + KEY_ENABLE_BOTTOM_FEEDERS, config.enableBottomFeeders)
            .putBoolean(p + KEY_ENABLE_CAT_VISITOR, config.enableCatVisitor)
            .putBoolean(p + KEY_CALM_ICON_MODE, config.calmIconMode)
            .remove(KEY_LEGACY_ENABLE_PREDATORS)
            .apply()
        writeIpcConfig(config, getQuickTileCommandSeqFromDisk())
        notifyWallpaperProcess()
    }

    /**
     * Switches cleanly to [targetScene] while restoring that scene's saved custom profile
     * (or smart scene-tailored defaults if never customized yet) and preserving global settings.
     */
    fun switchScenePreservingProfile(current: WallpaperConfig, targetScene: SceneBiome): WallpaperConfig {
        if (current.sceneBiome == targetScene) return current
        saveConfig(current)
        val p = scenePrefix(targetScene)
        if (!prefs.getBoolean(p + "saved", false)) {
            return when (targetScene) {
                SceneBiome.OCEAN -> current.copy(
                    sceneBiome = SceneBiome.OCEAN,
                    paletteFamily = if (current.paletteFamily == PaletteFamily.AMOLED) PaletteFamily.AMOLED else PaletteFamily.LAGOON,
                    weatherMode = WeatherMode.AUTO,
                    waterlinePercent = 36,
                    heroFishCount = 6,
                    waterClarity = 0.85f
                )
                SceneBiome.ZEN_POND -> current.copy(
                    sceneBiome = SceneBiome.ZEN_POND,
                    paletteFamily = if (current.paletteFamily == PaletteFamily.AMOLED) PaletteFamily.AMOLED else PaletteFamily.MOSS,
                    weatherMode = WeatherMode.CLEAR,
                    waterlinePercent = 38,
                    heroFishCount = 5,
                    waterClarity = 0.85f
                )
                SceneBiome.AQUARIUM -> current.copy(
                    sceneBiome = SceneBiome.AQUARIUM,
                    paletteFamily = if (current.paletteFamily == PaletteFamily.AMOLED) PaletteFamily.AMOLED else PaletteFamily.LAGOON,
                    waterlinePercent = 38,
                    heroFishCount = 6,
                    waterClarity = 0.85f,
                    enableBottomFeeders = true,
                    enableCatVisitor = true
                )
                SceneBiome.VIVARIUM -> current.copy(
                    sceneBiome = SceneBiome.VIVARIUM,
                    paletteFamily = if (current.paletteFamily == PaletteFamily.AMOLED) PaletteFamily.AMOLED else PaletteFamily.MOSS,
                    waterlinePercent = 36,
                    heroFishCount = 6,
                    waterClarity = 0.85f,
                    enableBottomFeeders = true,
                    enableCatVisitor = true
                )
            }
        }
        return current.copy(
            sceneBiome = targetScene,
            paletteFamily = PaletteFamily.fromId(prefs.getInt(p + KEY_PALETTE_FAMILY, current.paletteFamily.id)),
            weatherMode = WeatherMode.fromId(prefs.getInt(p + KEY_WEATHER_MODE, current.weatherMode.id)),
            waterlinePercent = prefs.getInt(p + KEY_WATERLINE_PCT, current.waterlinePercent).coerceIn(25, 65),
            heroFishCount = prefs.getInt(p + KEY_FISH_COUNT, current.heroFishCount).coerceIn(2, 9),
            waterClarity = prefs.getFloat(p + KEY_WATER_CLARITY, current.waterClarity).coerceIn(0.35f, 1.0f),
            enableBatteryLantern = prefs.getBoolean(p + KEY_BATTERY_LANTERN, current.enableBatteryLantern),
            huntMode = HuntMode.fromId(prefs.getInt(p + KEY_HUNT_MODE, current.huntMode.id)),
            enableBottomFeeders = prefs.getBoolean(p + KEY_ENABLE_BOTTOM_FEEDERS, current.enableBottomFeeders),
            enableCatVisitor = prefs.getBoolean(p + KEY_ENABLE_CAT_VISITOR, current.enableCatVisitor),
            calmIconMode = prefs.getBoolean(p + KEY_CALM_ICON_MODE, current.calmIconMode)
        )
    }

    fun clearAllSceneProfiles() {
        val editor = prefs.edit()
        for (biome in SceneBiome.entries) {
            val p = scenePrefix(biome)
            editor.remove(p + "saved")
                .remove(p + KEY_PALETTE_FAMILY)
                .remove(p + KEY_WEATHER_MODE)
                .remove(p + KEY_WATERLINE_PCT)
                .remove(p + KEY_FISH_COUNT)
                .remove(p + KEY_WATER_CLARITY)
                .remove(p + KEY_BATTERY_LANTERN)
                .remove(p + KEY_HUNT_MODE)
                .remove(p + KEY_ENABLE_BOTTOM_FEEDERS)
                .remove(p + KEY_ENABLE_CAT_VISITOR)
                .remove(p + KEY_CALM_ICON_MODE)
        }
        editor.apply()
    }

    private fun scenePrefix(biome: SceneBiome): String = "scene_" + biome.id.toString() + "_"

    fun triggerQuickTileCommand(): Int {
        val nextSeq = getQuickTileCommandSeqFromDisk() + 1
        prefs.edit().putInt(KEY_QUICK_TILE_SEQ, nextSeq).apply()
        writeIpcConfig(loadConfig(), nextSeq)
        notifyWallpaperProcess()
        return nextSeq
    }

    fun getQuickTileCommandSeq(): Int = getQuickTileCommandSeqFromDisk()

    fun recordCatchEvent(predatorName: String, preyName: String) {
        flushTelemetryBatch(1, 0, 0, "! " + predatorName + " caught " + preyName)
    }

    fun recordEscapeEvent(predatorName: String) {
        flushTelemetryBatch(0, 1, 0, "ok: school evaded " + predatorName)
    }

    fun recordCrownKoiLevelUp(speciesName: String) {
        flushTelemetryBatch(0, 0, 1, "* " + speciesName + " grew into elder crown!")
    }

    fun flushTelemetryBatch(
        deltaCatches: Int,
        deltaEscapes: Int,
        deltaCrowns: Int,
        lastEvent: String?
    ) {
        if (deltaCatches == 0 && deltaEscapes == 0 && deltaCrowns == 0 && lastEvent == null) return
        val props = readPropertiesSafe(ipcTelemetryFile) ?: Properties()
        val catches = (props.getProperty(KEY_STAT_CATCHES)?.toIntOrNull() ?: prefs.getInt(KEY_STAT_CATCHES, 0)) + deltaCatches
        val escapes = (props.getProperty(KEY_STAT_ESCAPES)?.toIntOrNull() ?: prefs.getInt(KEY_STAT_ESCAPES, 0)) + deltaEscapes
        val crowns = (props.getProperty(KEY_STAT_CROWNS)?.toIntOrNull() ?: prefs.getInt(KEY_STAT_CROWNS, 0)) + deltaCrowns
        val legendaries = props.getProperty(KEY_STAT_LEGENDARIES)?.toIntOrNull() ?: prefs.getInt(KEY_STAT_LEGENDARIES, 0)
        val ev = lastEvent ?: props.getProperty(KEY_LAST_EVENT) ?: prefs.getString(KEY_LAST_EVENT, "ok: calm waters") ?: "ok: calm waters"

        props.setProperty(KEY_STAT_CATCHES, catches.toString())
        props.setProperty(KEY_STAT_ESCAPES, escapes.toString())
        props.setProperty(KEY_STAT_CROWNS, crowns.toString())
        props.setProperty(KEY_STAT_LEGENDARIES, legendaries.toString())
        props.setProperty(KEY_LAST_EVENT, ev)
        writePropertiesAtomic(ipcTelemetryFile, props)

        prefs.edit()
            .putInt(KEY_STAT_CATCHES, catches)
            .putInt(KEY_STAT_ESCAPES, escapes)
            .putInt(KEY_STAT_CROWNS, crowns)
            .putString(KEY_LAST_EVENT, ev)
            .apply()
    }

    fun recordLegendarySighting(legendaryName: String) {
        val props = readPropertiesSafe(ipcTelemetryFile) ?: Properties()
        val count = (props.getProperty(KEY_STAT_LEGENDARIES)?.toIntOrNull() ?: prefs.getInt(KEY_STAT_LEGENDARIES, 0)) + 1
        val ev = "★ rare legendary: " + legendaryName + "!"
        props.setProperty(KEY_STAT_LEGENDARIES, count.toString())
        props.setProperty(KEY_LAST_EVENT, ev)
        writePropertiesAtomic(ipcTelemetryFile, props)

        prefs.edit()
            .putInt(KEY_STAT_LEGENDARIES, count)
            .putString(KEY_LAST_EVENT, ev)
            .apply()
    }

    fun getTotalLegendaries(): Int =
        readPropertiesSafe(ipcTelemetryFile)?.getProperty(KEY_STAT_LEGENDARIES)?.toIntOrNull()
            ?: prefs.getInt(KEY_STAT_LEGENDARIES, 0)

    fun getTotalCatches(): Int =
        readPropertiesSafe(ipcTelemetryFile)?.getProperty(KEY_STAT_CATCHES)?.toIntOrNull()
            ?: prefs.getInt(KEY_STAT_CATCHES, 0)

    fun getTotalEscapes(): Int =
        readPropertiesSafe(ipcTelemetryFile)?.getProperty(KEY_STAT_ESCAPES)?.toIntOrNull()
            ?: prefs.getInt(KEY_STAT_ESCAPES, 0)

    fun getTotalCrowns(): Int =
        readPropertiesSafe(ipcTelemetryFile)?.getProperty(KEY_STAT_CROWNS)?.toIntOrNull()
            ?: prefs.getInt(KEY_STAT_CROWNS, 0)

    fun getLastEvent(): String =
        readPropertiesSafe(ipcTelemetryFile)?.getProperty(KEY_LAST_EVENT)
            ?: prefs.getString(KEY_LAST_EVENT, "ok: calm waters")
            ?: "ok: calm waters"

    fun applyAppNightMode(themeMode: ThemeMode, timeCycleMode: TimeCycleMode = TimeCycleMode.AUTO_REALTIME) {
        val mode = when (themeMode) {
            ThemeMode.SOLAR -> {
                if (TimeOfDayPalette.isSolarDaytimeNow(timeCycleMode)) {
                    AppCompatDelegate.MODE_NIGHT_NO
                } else {
                    AppCompatDelegate.MODE_NIGHT_YES
                }
            }
            ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        const val ACTION_CONFIG_CHANGED = "com.example.koipond.ACTION_CONFIG_CHANGED"
        const val PREFS_NAME = "minamo_ascii_prefs"
        const val KEY_SCENE_BIOME = "scene_biome"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_CALM_ICON_MODE = "calm_icon_mode"
        const val KEY_PALETTE_FAMILY = "palette_family"
        const val KEY_TIME_CYCLE = "time_cycle"
        const val KEY_WEATHER_MODE = "weather_mode"
        const val KEY_WATERLINE_PCT = "waterline_pct"
        const val KEY_FISH_COUNT = "koi_count"
        const val KEY_WATER_CLARITY = "water_clarity"
        const val KEY_GRID_DENSITY = "grid_density"
        const val KEY_PERFORMANCE_MODE = "performance_mode"
        const val KEY_ENABLE_GYRO = "enable_gyro"
        const val KEY_BATTERY_LANTERN = "battery_lantern"
        const val KEY_HUNT_MODE = "hunt_mode"
        const val KEY_ENABLE_BOTTOM_FEEDERS = "enable_bottom_feeders"
        const val KEY_ENABLE_CAT_VISITOR = "enable_cat_visitor"
        const val KEY_QUICK_TILE_SEQ = "quick_tile_seq"
        const val KEY_STAT_CATCHES = "stat_catches"
        const val KEY_STAT_ESCAPES = "stat_escapes"
        const val KEY_STAT_CROWNS = "stat_crowns"
        const val KEY_STAT_LEGENDARIES = "stat_legendaries"
        const val KEY_LAST_EVENT = "last_event"
        // Legacy keys for seamless preference migration
        private const val KEY_LEGACY_ENABLE_PREDATORS = "enable_predators"
        private const val KEY_LEGACY_POWER_SAVE_MODE = "power_save_mode"
        private const val KEY_LEGACY_TARGET_FPS = "target_fps"
    }
}
