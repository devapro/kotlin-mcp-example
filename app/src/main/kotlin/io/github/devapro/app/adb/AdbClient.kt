package io.github.devapro.app.adb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.w3c.dom.Element as XmlElement

/**
 * ADB client for executing Android Debug Bridge commands
 */
class AdbClient {
    private val logger = LoggerFactory.getLogger(AdbClient::class.java)
    private val commandTimeout = 30L // seconds
    private val uiDumpPath = "/sdcard/window_dump.xml"

    /**
     * Find Android SDK root directory
     * Checks environment variables and common locations
     */
    private fun findAndroidSdkRoot(): String? {
        // Check environment variables
        val envVars = listOf("ANDROID_SDK_ROOT", "ANDROID_HOME")
        for (envVar in envVars) {
            val sdkRoot = System.getenv(envVar)
            if (sdkRoot != null) {
                val sdkDir = File(sdkRoot)
                if (sdkDir.exists() && sdkDir.isDirectory) {
                    logger.debug("Found Android SDK via $envVar: $sdkRoot")
                    return sdkRoot
                }
            }
        }

        // Check common default locations
        val userHome = System.getProperty("user.home")
        val commonPaths = when {
            System.getProperty("os.name").lowercase().contains("mac") -> listOf(
                "$userHome/Library/Android/sdk",
                "/usr/local/android-sdk"
            )
            System.getProperty("os.name").lowercase().contains("windows") -> listOf(
                "${System.getenv("LOCALAPPDATA")}\\Android\\Sdk",
                "C:\\Android\\Sdk"
            )
            else -> listOf( // Linux
                "$userHome/Android/Sdk",
                "/opt/android-sdk"
            )
        }

        for (path in commonPaths) {
            val sdkDir = File(path)
            if (sdkDir.exists() && sdkDir.isDirectory) {
                logger.debug("Found Android SDK at default location: $path")
                return path
            }
        }

        return null
    }

    /**
     * Get emulator executable path
     * Returns full path to emulator command
     */
    private fun getEmulatorPath(): String {
        val sdkRoot = findAndroidSdkRoot()
            ?: throw AdbException(
                "Android SDK not found. Please set ANDROID_SDK_ROOT or ANDROID_HOME environment variable, " +
                "or install Android SDK at a default location."
            )

        val emulatorPath = File(sdkRoot, "emulator${File.separator}emulator")
        if (!emulatorPath.exists()) {
            throw AdbException(
                "Emulator not found at: ${emulatorPath.absolutePath}. " +
                "Please install Android Emulator via Android Studio SDK Manager."
            )
        }

        return emulatorPath.absolutePath
    }

    /**
     * Execute a generic command (not necessarily ADB)
     */
    private suspend fun executeGenericCommand(
        command: List<String>,
        timeout: Long = commandTimeout,
        background: Boolean = false
    ): CommandResult = withContext(Dispatchers.IO) {
        logger.debug("Executing: ${command.joinToString(" ")}")

        try {
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()

            if (background) {
                // For background processes (like emulator), just start and return
                logger.debug("Started background process")
                return@withContext CommandResult(0, "Process started in background")
            }

            val output = process.inputStream.bufferedReader().use { it.readText() }
            val completed = process.waitFor(timeout, TimeUnit.SECONDS)

            if (!completed) {
                process.destroyForcibly()
                throw AdbException("Command timeout after $timeout seconds")
            }

            val code = process.exitValue()
            logger.debug("Exit code: $code, Output length: ${output.length}")

            CommandResult(code, output.trim())
        } catch (e: IOException) {
            logger.error("Failed to execute command", e)
            throw AdbException("Command failed: ${e.message}. Is the command installed and in PATH?", e)
        }
    }

    /**
     * Execute an ADB command with optional device targeting
     */
    suspend fun executeCommand(
        command: List<String>,
        deviceId: String? = null,
        timeout: Long = commandTimeout
    ): CommandResult {
        val fullCommand = if (deviceId != null) {
            listOf("adb", "-s", deviceId) + command
        } else {
            listOf("adb") + command
        }

        return executeGenericCommand(fullCommand, timeout)
    }

    /**
     * List all connected devices
     */
    suspend fun listDevices(): List<Device> {
        val result = executeCommand(listOf("devices"))

        return result.output.lines()
            .drop(1) // Skip "List of devices attached"
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split(Regex("\\s+"))
                if (parts.size >= 2) {
                    Device(serial = parts[0], state = parts[1])
                } else null
            }
            .filter { it.state != "offline" && it.state != "unauthorized" }
    }

    /**
     * Resolve device ID with auto-targeting logic
     * - If deviceId is specified, validate it exists
     * - If single device is connected, auto-select it
     * - If multiple devices, require deviceId
     * - If no devices, throw exception
     */
    suspend fun resolveDevice(deviceId: String?): String {
        val devices = listDevices()

        return when {
            devices.isEmpty() -> throw AdbException("No devices connected")
            deviceId != null -> {
                if (devices.none { it.serial == deviceId }) {
                    throw AdbException("Device not found: $deviceId. Available: ${devices.map { it.serial }}")
                }
                deviceId
            }
            devices.size == 1 -> {
                logger.debug("Auto-selecting single device: ${devices[0].serial}")
                devices[0].serial
            }
            else -> throw AdbException(
                "Multiple devices connected. Please specify device_id. Available: ${devices.map { it.serial }}"
            )
        }
    }

    /**
     * Get list of connected devices
     */
    suspend fun getDevices(): List<Device> = listDevices()

    /**
     * Launch an app by package name
     */
    suspend fun openApp(packageName: String, deviceId: String?) {
        val device = resolveDevice(deviceId)
        val result = executeCommand(
            listOf("shell", "monkey", "-p", packageName, "-c", "android.intent.category.LAUNCHER", "1"),
            device
        )
        if (!result.isSuccess || result.output.contains("Error", ignoreCase = true) ||
            result.output.contains("No activities found", ignoreCase = true)) {
            throw AdbException("Failed to launch app: ${result.output}")
        }
    }

    /**
     * Find and open an app by its display name
     * 1. Press HOME to show home screen
     * 2. Wait for UI to settle
     * 3. Find app icon by name
     * 4. Tap on the app icon
     */
    suspend fun openAppByName(appName: String, deviceId: String?) {
        val device = resolveDevice(deviceId)

        logger.debug("Pressing HOME button to show home screen")
        // Press HOME key (keycode 3)
        pressKey(3, device)

        // Wait for UI to settle
        logger.debug("Waiting for home screen to load")
        delay(1500) // 1.5 seconds

        logger.debug("Searching for app with name: $appName")

        // Try to find the app by text first
        var element = findElement(ElementSelector(text = appName), device)

        // If not found by exact text, try by content-desc
        if (element == null) {
            logger.debug("App not found by text, trying content-desc")
            element = findElement(ElementSelector(contentDesc = appName), device)
        }

        // If still not found, try case-insensitive search by scanning all elements
        if (element == null) {
            logger.debug("App not found by exact match, trying case-insensitive search")
            element = findElementByNameCaseInsensitive(appName, device)
        }

        if (element == null) {
            throw AdbException("App not found on home screen: $appName. Make sure the app is visible on the current home screen page.")
        }

        logger.debug("App found at (${element.bounds.centerX}, ${element.bounds.centerY}), tapping")

        // Tap on the center of the app icon
        tapScreen(element.bounds.centerX, element.bounds.centerY, device)

        // Wait for app to launch
        delay(1000)

        logger.info("Successfully opened app: $appName")
    }

    /**
     * Find element by name with case-insensitive matching
     */
    private suspend fun findElementByNameCaseInsensitive(appName: String, deviceId: String): Element? {
        val device = resolveDevice(deviceId)

        // Dump UI hierarchy
        val dumpResult = executeCommand(
            listOf("shell", "uiautomator", "dump", uiDumpPath),
            device
        )
        if (!dumpResult.isSuccess) {
            throw AdbException("Failed to dump UI hierarchy: ${dumpResult.output}")
        }

        // Pull XML file
        val tempFile = File.createTempFile("ui_dump_", ".xml")
        try {
            val pullResult = executeCommand(
                listOf("pull", uiDumpPath, tempFile.absolutePath),
                device
            )
            if (!pullResult.isSuccess) {
                throw AdbException("Failed to pull UI hierarchy: ${pullResult.output}")
            }

            val xml = tempFile.readText()
            return XmlParser.findElementCaseInsensitive(xml, appName)
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Find UI element by selector and return its properties
     */
    suspend fun findElement(selector: ElementSelector, deviceId: String?): Element? {
        val device = resolveDevice(deviceId)

        // Dump UI hierarchy
        val dumpResult = executeCommand(
            listOf("shell", "uiautomator", "dump", uiDumpPath),
            device
        )
        if (!dumpResult.isSuccess) {
            throw AdbException("Failed to dump UI hierarchy: ${dumpResult.output}")
        }

        // Pull XML file
        val tempFile = File.createTempFile("ui_dump_", ".xml")
        try {
            val pullResult = executeCommand(
                listOf("pull", uiDumpPath, tempFile.absolutePath),
                device
            )
            if (!pullResult.isSuccess) {
                throw AdbException("Failed to pull UI hierarchy: ${pullResult.output}")
            }

            val xml = tempFile.readText()
            return XmlParser.findElement(xml, selector)
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Tap screen at specific coordinates
     */
    suspend fun tapScreen(x: Int, y: Int, deviceId: String?) {
        val device = resolveDevice(deviceId)
        val result = executeCommand(
            listOf("shell", "input", "tap", x.toString(), y.toString()),
            device
        )
        if (!result.isSuccess) {
            throw AdbException("Failed to tap: ${result.output}")
        }
    }

    /**
     * Swipe from one coordinate to another
     */
    suspend fun swipeScreen(x1: Int, y1: Int, x2: Int, y2: Int, duration: Int?, deviceId: String?) {
        val device = resolveDevice(deviceId)
        val durationMs = duration ?: 300
        val result = executeCommand(
            listOf("shell", "input", "swipe", x1.toString(), y1.toString(),
                x2.toString(), y2.toString(), durationMs.toString()),
            device
        )
        if (!result.isSuccess) {
            throw AdbException("Failed to swipe: ${result.output}")
        }
    }

    /**
     * Input text into currently focused field
     * Spaces are replaced with %s for shell compatibility
     */
    suspend fun inputText(text: String, deviceId: String?) {
        val device = resolveDevice(deviceId)
        // Replace spaces with %s for shell compatibility
        val escapedText = text.replace(" ", "%s")
        val result = executeCommand(
            listOf("shell", "input", "text", escapedText),
            device
        )
        if (!result.isSuccess) {
            throw AdbException("Failed to input text: ${result.output}")
        }
    }

    /**
     * Press a key by keycode
     * Common keycodes: BACK=4, HOME=3, ENTER=66, DELETE=67
     */
    suspend fun pressKey(keycode: Int, deviceId: String?) {
        val device = resolveDevice(deviceId)
        val result = executeCommand(
            listOf("shell", "input", "keyevent", keycode.toString()),
            device
        )
        if (!result.isSuccess) {
            throw AdbException("Failed to press key: ${result.output}")
        }
    }

    /**
     * Clear all app data and cache
     */
    suspend fun clearAppData(packageName: String, deviceId: String?) {
        val device = resolveDevice(deviceId)
        val result = executeCommand(
            listOf("shell", "pm", "clear", packageName),
            device
        )
        if (!result.isSuccess || !result.output.contains("Success", ignoreCase = true)) {
            throw AdbException("Failed to clear app data: ${result.output}")
        }
    }

    /**
     * Clear app data and immediately restart the app
     */
    suspend fun clearAndRestart(packageName: String, deviceId: String?) {
        val device = resolveDevice(deviceId)
        val result = executeCommand(
            listOf("shell", "pm clear $packageName && monkey -p $packageName -c android.intent.category.LAUNCHER 1"),
            device
        )
        if (!result.isSuccess) {
            throw AdbException("Failed to clear and restart: ${result.output}")
        }
    }

    /**
     * Set global HTTP proxy
     */
    suspend fun setProxy(ip: String, port: Int, deviceId: String?) {
        val device = resolveDevice(deviceId)
        val result = executeCommand(
            listOf("shell", "settings", "put", "global", "http_proxy", "$ip:$port"),
            device
        )
        if (!result.isSuccess) {
            throw AdbException("Failed to set proxy: ${result.output}")
        }
    }

    /**
     * Remove global HTTP proxy
     */
    suspend fun removeProxy(deviceId: String?) {
        val device = resolveDevice(deviceId)
        val result = executeCommand(
            listOf("shell", "settings", "put", "global", "http_proxy", ":0"),
            device
        )
        if (!result.isSuccess) {
            throw AdbException("Failed to remove proxy: ${result.output}")
        }
    }

    /**
     * List available Android Virtual Devices (emulators)
     */
    suspend fun listEmulators(): List<String> {
        logger.debug("Listing available emulators")
        val emulatorPath = getEmulatorPath()
        val result = executeGenericCommand(listOf(emulatorPath, "-list-avds"), timeout = 10)

        if (!result.isSuccess) {
            throw AdbException("Failed to list emulators: ${result.output}")
        }

        return result.output.lines()
            .filter { it.isNotBlank() }
            .map { it.trim() }
    }

    /**
     * Start an Android emulator
     * @param avdName Name of the Android Virtual Device to start
     * @param noWindow If true, starts emulator without UI window (headless mode)
     * @param wipeData If true, wipes user data before starting
     */
    suspend fun startEmulator(avdName: String, noWindow: Boolean = false, wipeData: Boolean = false) {
        logger.debug("Starting emulator: $avdName (noWindow=$noWindow, wipeData=$wipeData)")

        val emulatorPath = getEmulatorPath()

        // Build emulator command
        val command = mutableListOf(emulatorPath, "-avd", avdName)

        if (noWindow) {
            command.add("-no-window")
            command.add("-no-audio")
        }

        if (wipeData) {
            command.add("-wipe-data")
        }

        // Start emulator in background
        val result = executeGenericCommand(command, background = true)

        if (!result.isSuccess) {
            throw AdbException("Failed to start emulator: ${result.output}")
        }

        logger.info("Emulator $avdName started in background. It may take a minute to boot.")

        // Wait a moment for emulator to start initializing
        delay(2000)
    }

    /**
     * Wait for an emulator to boot completely
     * @param timeout Maximum time to wait in seconds (default 120)
     */
    suspend fun waitForEmulatorBoot(timeout: Long = 120): String {
        logger.debug("Waiting for emulator to boot (timeout: ${timeout}s)")

        val startTime = System.currentTimeMillis()
        val timeoutMs = timeout * 1000

        while (System.currentTimeMillis() - startTime < timeoutMs) {
            // Check if any emulator is online
            val devices = listDevices()
            val emulator = devices.firstOrNull { it.serial.startsWith("emulator-") && it.state == "device" }

            if (emulator != null) {
                logger.debug("Found booted emulator: ${emulator.serial}")

                // Additional check: verify boot is complete
                try {
                    val bootResult = executeCommand(
                        listOf("shell", "getprop", "sys.boot_completed"),
                        emulator.serial,
                        timeout = 5
                    )

                    if (bootResult.output.trim() == "1") {
                        logger.info("Emulator ${emulator.serial} is fully booted")
                        return emulator.serial
                    }
                } catch (e: Exception) {
                    logger.debug("Boot check failed, retrying: ${e.message}")
                }
            }

            // Wait before next check
            delay(3000) // 3 seconds
        }

        throw AdbException("Emulator did not boot within ${timeout} seconds")
    }
}

/**
 * Connected Android device
 */
@Serializable
data class Device(
    val serial: String,
    val state: String
)

/**
 * UI element with bounds and properties
 */
@Serializable
data class Element(
    val bounds: Bounds,
    val text: String? = null,
    val resourceId: String? = null,
    val contentDesc: String? = null,
    val className: String? = null
)

/**
 * Element bounds with coordinate calculations
 */
@Serializable
data class Bounds(
    val x1: Int,
    val y1: Int,
    val x2: Int,
    val y2: Int
) {
    val centerX: Int get() = (x1 + x2) / 2
    val centerY: Int get() = (y1 + y2) / 2
}

/**
 * Selector for finding UI elements
 */
data class ElementSelector(
    val text: String? = null,
    val resourceId: String? = null,
    val contentDesc: String? = null
) {
    /**
     * Check if XML element matches this selector
     */
    fun matches(element: XmlElement): Boolean {
        val nodeText = element.getAttribute("text")
        val nodeResourceId = element.getAttribute("resource-id")
        val nodeContentDesc = element.getAttribute("content-desc")

        return (text == null || nodeText == text) &&
                (resourceId == null || nodeResourceId == resourceId) &&
                (contentDesc == null || nodeContentDesc == contentDesc)
    }
}

/**
 * Command execution result
 */
data class CommandResult(
    val exitCode: Int,
    val output: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}

/**
 * ADB-specific exception
 */
class AdbException(message: String, cause: Throwable? = null) : Exception(message, cause)
