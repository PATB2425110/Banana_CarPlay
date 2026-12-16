package com.shilapi.xcertplay.airplay

/** Display insets in pixels, used for CarPlay viewArea and safeArea declarations. */
data class AirPlayInsets(
    val top: Int = 0,
    val bottom: Int = 0,
    val left: Int = 0,
    val right: Int = 0,
)

/** One view area + safe area preset declared inside `displays[].viewAreas`. */
data class AirPlayViewArea(
    val viewArea: AirPlayInsets,
    val safeArea: AirPlayInsets,
    val drawUIOutsideSafeArea: Boolean = true,
    val widthPhysicalMm: Int? = null,
    val heightPhysicalMm: Int? = null,
    val statusBarEdge: Int? = null,
)

/** One display advertised to the phone in /info. */
data class AirPlayDisplayConfig(
    val widthPixels: Int,
    val heightPixels: Int,
    val widthPhysicalMm: Int? = null,
    val heightPhysicalMm: Int? = null,
    val fps: Int = 60,
    val primaryInputDevice: Int = 1,
    val viewArea: AirPlayInsets? = null,
    val safeArea: AirPlayInsets? = null,
    val safeAreaDrawOutside: Boolean? = null,
    val initialUrl: String? = null,
    val viewAreas: List<AirPlayViewArea> = emptyList(),
    val initialViewAreaIndex: Int = 0,
)

/** One OEM homescreen icon. */
data class AirPlayIcon(
    val widthPixels: Int,
    val heightPixels: Int,
    val data: ByteArray,
)

/** Immutable accessory configuration consumed by the AirPlay session server. */
data class AirPlayConfig(
    val deviceName: String,
    val deviceId: String,
    val btMac: String,
    val sourceVersion: String,
    val main: AirPlayDisplayConfig,
    val cluster: AirPlayDisplayConfig? = null,
    val rightHandDrive: Boolean = false,
    val port: Int = 7000,
    val entertainmentSampleRate: Int = 48000,
    val hevc: Boolean = false,
    val disableAudioOutput: Boolean = false,
    val microphone: Boolean = false,
    val wirelessAudio: Boolean = false,
    val experimentalBufferedLpcm: Boolean = false,
    val audioQuality: AudioQualitySettings = AudioQualitySettings(),
    val manufacturer: String = "xcertplay",
    val model: String = "xcertplay",
    val oemLabel: String = "xcertplay",
    val icons: List<AirPlayIcon> = emptyList(),
) {
    /**
     * Dynamically updates main display dimensions/viewAreas while keeping HEVC capability,
     * maxFPS (`main.fps`), identity, audio formats, and cluster settings intact.
     */
    fun withMainDisplayGeometry(
        widthPixels: Int = main.widthPixels,
        heightPixels: Int = main.heightPixels,
        widthPhysicalMm: Int? = main.widthPhysicalMm,
        heightPhysicalMm: Int? = main.heightPhysicalMm,
        viewAreas: List<AirPlayViewArea> = main.viewAreas,
        initialViewAreaIndex: Int = main.initialViewAreaIndex,
        fps: Int = main.fps,
    ): AirPlayConfig = copy(
        main = main.copy(
            widthPixels = widthPixels,
            heightPixels = heightPixels,
            widthPhysicalMm = widthPhysicalMm,
            heightPhysicalMm = heightPhysicalMm,
            fps = fps,
            viewAreas = viewAreas,
            initialViewAreaIndex = initialViewAreaIndex,
        ),
    )
}
