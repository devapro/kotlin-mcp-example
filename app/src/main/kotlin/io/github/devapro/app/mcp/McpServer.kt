package io.github.devapro.app.mcp

import io.github.devapro.app.adb.AdbClient
import io.github.devapro.app.adb.AdbException
import io.github.devapro.app.adb.ElementSelector
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.modelcontextprotocol.kotlin.sdk.*
import io.modelcontextprotocol.kotlin.sdk.server.*
import kotlinx.serialization.json.*
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("io.github.devapro.app.mcp.McpServer")

fun createMcpServer(adbClient: AdbClient): Server {
    logger.info("Creating MCP server with ADB integration")
    val server = Server(
        serverInfo = Implementation(name = "adb-mcp-server", version = "1.0.0"),
        options = ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools(listChanged = null),
                logging = null,
                prompts = null,
                resources = null
            )
        )
    )

    // Tool 1: List devices
    logger.info("Registering tool: list_devices")
    server.addTool(
        name = "list_devices",
        description = "List all connected Android devices with their serial numbers and states"
    ) { request ->
        logger.info("Tool called: list_devices")
        try {
            val devices = adbClient.getDevices()
            val text = if (devices.isEmpty()) {
                "No devices connected"
            } else {
                "Connected devices:\n" + devices.joinToString("\n") {
                    "- ${it.serial} (${it.state})"
                }
            }
            logger.info("Successfully listed ${devices.size} device(s)")
            CallToolResult(content = listOf(TextContent(text)))
        } catch (e: AdbException) {
            logger.error("Failed to list devices", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to list devices: ${e.message}"))
            )
        }
    }

    // Tool 2: Open app
//    logger.info("Registering tool: open_app")
//    server.addTool(
//        name = "open_app",
//        description = "Launch an Android app by package name",
//        inputSchema = Tool.Input(
//            properties = buildJsonObject {
//                putJsonObject("package_name") {
//                    put("type", "string")
//                    put("description", "App package name (e.g., com.android.chrome)")
//                }
//                putJsonObject("device_id") {
//                    put("type", "string")
//                    put("description", "Device serial number (optional if only one device connected)")
//                }
//            },
//            required = listOf("package_name")
//        )
//    ) { request ->
//        val packageName = request.arguments["package_name"]?.jsonPrimitive?.contentOrNull
//        val deviceId = request.arguments["device_id"]?.jsonPrimitive?.contentOrNull
//        logger.info("Tool called: open_app, package=$packageName, device=$deviceId")
//        try {
//            val validatedPackage = packageName ?: throw IllegalArgumentException("package_name is required")
//            adbClient.openApp(validatedPackage, deviceId)
//            logger.info("Successfully launched $validatedPackage")
//            CallToolResult(content = listOf(TextContent("Successfully launched $validatedPackage")))
//        } catch (e: Exception) {
//            logger.error("Failed to open app", e)
//            CallToolResult(
//                isError = true,
//                content = listOf(TextContent("Failed to open app: ${e.message}"))
//            )
//        }
//    }

    // Tool 3: Open app by name
    logger.info("Registering tool: open_app_by_name")
    server.addTool(
        name = "open_app_by_name",
        description = "Find and launch an Android app by its display name. Presses HOME, searches for app icon on home screen, and taps it.",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("app_name") {
                    put("type", "string")
                    put("description", "App display name as shown on home screen (e.g., Chrome, Settings, Maps)")
                }
                putJsonObject("device_id") {
                    put("type", "string")
                    put("description", "Device serial number (optional if only one device connected)")
                }
            },
            required = listOf("app_name")
        )
    ) { request ->
        val appName = request.arguments["app_name"]?.jsonPrimitive?.contentOrNull
        val deviceId = request.arguments["device_id"]?.jsonPrimitive?.contentOrNull
        logger.info("Tool called: open_app_by_name, app=$appName, device=$deviceId")
        try {
            val validatedAppName = appName ?: throw IllegalArgumentException("app_name is required")
            adbClient.openAppByName(validatedAppName, deviceId)
            logger.info("Successfully opened app: $validatedAppName")
            CallToolResult(content = listOf(TextContent("Successfully opened app: $validatedAppName")))
        } catch (e: Exception) {
            logger.error("Failed to open app by name", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to open app by name: ${e.message}"))
            )
        }
    }

    // Tool 4: Find element
    logger.info("Registering tool: find_element")
    server.addTool(
        name = "find_element",
        description = "Find UI element and return its coordinates. Use text, resource_id, or content_desc to locate element",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("text") {
                    put("type", "string")
                    put("description", "Element text to search for")
                }
                putJsonObject("resource_id") {
                    put("type", "string")
                    put("description", "Element resource ID (e.g., com.example:id/button)")
                }
                putJsonObject("content_desc") {
                    put("type", "string")
                    put("description", "Element content description")
                }
                putJsonObject("device_id") {
                    put("type", "string")
                    put("description", "Device serial number (optional)")
                }
            },
            required = listOf()
        )
    ) { request ->
        val text = request.arguments["text"]?.jsonPrimitive?.contentOrNull
        val resourceId = request.arguments["resource_id"]?.jsonPrimitive?.contentOrNull
        val contentDesc = request.arguments["content_desc"]?.jsonPrimitive?.contentOrNull
        val deviceId = request.arguments["device_id"]?.jsonPrimitive?.contentOrNull
        logger.info("Tool called: find_element, text=$text, resourceId=$resourceId, contentDesc=$contentDesc")
        try {
            if (text == null && resourceId == null && contentDesc == null) {
                throw IllegalArgumentException("At least one selector (text, resource_id, content_desc) is required")
            }
            val selector = ElementSelector(text, resourceId, contentDesc)
            val element = adbClient.findElement(selector, deviceId)
            if (element != null) {
                logger.info("Element found at center (${element.bounds.centerX}, ${element.bounds.centerY})")
                CallToolResult(content = listOf(TextContent(
                    "Element found:\n" +
                    "Bounds: [${element.bounds.x1},${element.bounds.y1}][${element.bounds.x2},${element.bounds.y2}]\n" +
                    "Center: (${element.bounds.centerX}, ${element.bounds.centerY})\n" +
                    "Text: ${element.text ?: "null"}\n" +
                    "Resource ID: ${element.resourceId ?: "null"}\n" +
                    "Content Desc: ${element.contentDesc ?: "null"}\n" +
                    "Class: ${element.className ?: "null"}"
                )))
            } else {
                logger.warn("Element not found with selector: $selector")
                CallToolResult(
                    isError = true,
                    content = listOf(TextContent("Element not found with selector: $selector"))
                )
            }
        } catch (e: Exception) {
            logger.error("Failed to find element", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to find element: ${e.message}"))
            )
        }
    }

    // Tool 4: Tap screen
    logger.info("Registering tool: tap_screen")
    server.addTool(
        name = "tap_screen",
        description = "Simulate a tap at specific screen coordinates",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("x") {
                    put("type", "number")
                    put("description", "X coordinate")
                }
                putJsonObject("y") {
                    put("type", "number")
                    put("description", "Y coordinate")
                }
                putJsonObject("device_id") {
                    put("type", "string")
                    put("description", "Device serial number (optional)")
                }
            },
            required = listOf("x", "y")
        )
    ) { request ->
        val x = request.arguments["x"]?.jsonPrimitive?.intOrNull
        val y = request.arguments["y"]?.jsonPrimitive?.intOrNull
        val deviceId = request.arguments["device_id"]?.jsonPrimitive?.contentOrNull
        logger.info("Tool called: tap_screen, x=$x, y=$y")
        try {
            val validatedX = x ?: throw IllegalArgumentException("x coordinate is required")
            val validatedY = y ?: throw IllegalArgumentException("y coordinate is required")
            adbClient.tapScreen(validatedX, validatedY, deviceId)
            logger.info("Successfully tapped at ($validatedX, $validatedY)")
            CallToolResult(content = listOf(TextContent("Tapped at ($validatedX, $validatedY)")))
        } catch (e: Exception) {
            logger.error("Failed to tap screen", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to tap screen: ${e.message}"))
            )
        }
    }

    // Tool 5: Swipe screen
    logger.info("Registering tool: swipe_screen")
    server.addTool(
        name = "swipe_screen",
        description = "Simulate a swipe gesture from (x1,y1) to (x2,y2)",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("x1") {
                    put("type", "number")
                    put("description", "Start X coordinate")
                }
                putJsonObject("y1") {
                    put("type", "number")
                    put("description", "Start Y coordinate")
                }
                putJsonObject("x2") {
                    put("type", "number")
                    put("description", "End X coordinate")
                }
                putJsonObject("y2") {
                    put("type", "number")
                    put("description", "End Y coordinate")
                }
                putJsonObject("duration") {
                    put("type", "number")
                    put("description", "Swipe duration in milliseconds (optional, default 300)")
                }
                putJsonObject("device_id") {
                    put("type", "string")
                    put("description", "Device serial number (optional)")
                }
            },
            required = listOf("x1", "y1", "x2", "y2")
        )
    ) { request ->
        val x1 = request.arguments["x1"]?.jsonPrimitive?.intOrNull
        val y1 = request.arguments["y1"]?.jsonPrimitive?.intOrNull
        val x2 = request.arguments["x2"]?.jsonPrimitive?.intOrNull
        val y2 = request.arguments["y2"]?.jsonPrimitive?.intOrNull
        val duration = request.arguments["duration"]?.jsonPrimitive?.intOrNull
        val deviceId = request.arguments["device_id"]?.jsonPrimitive?.contentOrNull
        logger.info("Tool called: swipe_screen, ($x1,$y1) to ($x2,$y2)")
        try {
            val validatedX1 = x1 ?: throw IllegalArgumentException("x1 is required")
            val validatedY1 = y1 ?: throw IllegalArgumentException("y1 is required")
            val validatedX2 = x2 ?: throw IllegalArgumentException("x2 is required")
            val validatedY2 = y2 ?: throw IllegalArgumentException("y2 is required")
            adbClient.swipeScreen(validatedX1, validatedY1, validatedX2, validatedY2, duration, deviceId)
            logger.info("Successfully swiped from ($validatedX1, $validatedY1) to ($validatedX2, $validatedY2)")
            CallToolResult(content = listOf(TextContent("Swiped from ($validatedX1, $validatedY1) to ($validatedX2, $validatedY2)")))
        } catch (e: Exception) {
            logger.error("Failed to swipe", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to swipe: ${e.message}"))
            )
        }
    }

    // Tool 6: Input text
    logger.info("Registering tool: input_text")
    server.addTool(
        name = "input_text",
        description = "Type text into the currently focused input field",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("text") {
                    put("type", "string")
                    put("description", "Text to input")
                }
                putJsonObject("device_id") {
                    put("type", "string")
                    put("description", "Device serial number (optional)")
                }
            },
            required = listOf("text")
        )
    ) { request ->
        val text = request.arguments["text"]?.jsonPrimitive?.contentOrNull
        val deviceId = request.arguments["device_id"]?.jsonPrimitive?.contentOrNull
        logger.info("Tool called: input_text, text=$text")
        try {
            val validatedText = text ?: throw IllegalArgumentException("text is required")
            adbClient.inputText(validatedText, deviceId)
            logger.info("Successfully input text")
            CallToolResult(content = listOf(TextContent("Input text: $validatedText")))
        } catch (e: Exception) {
            logger.error("Failed to input text", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to input text: ${e.message}"))
            )
        }
    }

    // Tool 7: Press key
    logger.info("Registering tool: press_key")
    server.addTool(
        name = "press_key",
        description = "Simulate a key press. Common keycodes: BACK=4, HOME=3, ENTER=66, DELETE=67",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("keycode") {
                    put("type", "number")
                    put("description", "Android keycode (e.g., 4 for BACK, 3 for HOME, 66 for ENTER)")
                }
                putJsonObject("device_id") {
                    put("type", "string")
                    put("description", "Device serial number (optional)")
                }
            },
            required = listOf("keycode")
        )
    ) { request ->
        val keycode = request.arguments["keycode"]?.jsonPrimitive?.intOrNull
        val deviceId = request.arguments["device_id"]?.jsonPrimitive?.contentOrNull
        logger.info("Tool called: press_key, keycode=$keycode")
        try {
            val validatedKeycode = keycode ?: throw IllegalArgumentException("keycode is required")
            adbClient.pressKey(validatedKeycode, deviceId)
            logger.info("Successfully pressed key $validatedKeycode")
            CallToolResult(content = listOf(TextContent("Pressed key $validatedKeycode")))
        } catch (e: Exception) {
            logger.error("Failed to press key", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to press key: ${e.message}"))
            )
        }
    }

    // Tool 8: Clear app data
    logger.info("Registering tool: clear_app_data")
    server.addTool(
        name = "clear_app_data",
        description = "Clear all data and cache for an app",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("package_name") {
                    put("type", "string")
                    put("description", "App package name")
                }
                putJsonObject("device_id") {
                    put("type", "string")
                    put("description", "Device serial number (optional)")
                }
            },
            required = listOf("package_name")
        )
    ) { request ->
        val packageName = request.arguments["package_name"]?.jsonPrimitive?.contentOrNull
        val deviceId = request.arguments["device_id"]?.jsonPrimitive?.contentOrNull
        logger.info("Tool called: clear_app_data, package=$packageName")
        try {
            val validatedPackage = packageName ?: throw IllegalArgumentException("package_name is required")
            adbClient.clearAppData(validatedPackage, deviceId)
            logger.info("Successfully cleared data for $validatedPackage")
            CallToolResult(content = listOf(TextContent("Cleared data for $validatedPackage")))
        } catch (e: Exception) {
            logger.error("Failed to clear app data", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to clear app data: ${e.message}"))
            )
        }
    }

    // Tool 9: Clear and restart
    logger.info("Registering tool: clear_and_restart")
    server.addTool(
        name = "clear_and_restart",
        description = "Clear app data and immediately restart the app",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("package_name") {
                    put("type", "string")
                    put("description", "App package name")
                }
                putJsonObject("device_id") {
                    put("type", "string")
                    put("description", "Device serial number (optional)")
                }
            },
            required = listOf("package_name")
        )
    ) { request ->
        val packageName = request.arguments["package_name"]?.jsonPrimitive?.contentOrNull
        val deviceId = request.arguments["device_id"]?.jsonPrimitive?.contentOrNull
        logger.info("Tool called: clear_and_restart, package=$packageName")
        try {
            val validatedPackage = packageName ?: throw IllegalArgumentException("package_name is required")
            adbClient.clearAndRestart(validatedPackage, deviceId)
            logger.info("Successfully cleared data and restarted $validatedPackage")
            CallToolResult(content = listOf(TextContent("Cleared data and restarted $validatedPackage")))
        } catch (e: Exception) {
            logger.error("Failed to clear and restart", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to clear and restart: ${e.message}"))
            )
        }
    }

    // Tool 10: Set proxy
    logger.info("Registering tool: set_proxy")
    server.addTool(
        name = "set_proxy",
        description = "Set global HTTP proxy on the device",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("ip") {
                    put("type", "string")
                    put("description", "Proxy IP address")
                }
                putJsonObject("port") {
                    put("type", "number")
                    put("description", "Proxy port number")
                }
                putJsonObject("device_id") {
                    put("type", "string")
                    put("description", "Device serial number (optional)")
                }
            },
            required = listOf("ip", "port")
        )
    ) { request ->
        val ip = request.arguments["ip"]?.jsonPrimitive?.contentOrNull
        val port = request.arguments["port"]?.jsonPrimitive?.intOrNull
        val deviceId = request.arguments["device_id"]?.jsonPrimitive?.contentOrNull
        logger.info("Tool called: set_proxy, ip=$ip, port=$port")
        try {
            val validatedIp = ip ?: throw IllegalArgumentException("ip is required")
            val validatedPort = port ?: throw IllegalArgumentException("port is required")
            adbClient.setProxy(validatedIp, validatedPort, deviceId)
            logger.info("Successfully set proxy to $validatedIp:$validatedPort")
            CallToolResult(content = listOf(TextContent("Proxy set to $validatedIp:$validatedPort")))
        } catch (e: Exception) {
            logger.error("Failed to set proxy", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to set proxy: ${e.message}"))
            )
        }
    }

    // Tool 11: Remove proxy
    logger.info("Registering tool: remove_proxy")
    server.addTool(
        name = "remove_proxy",
        description = "Remove global HTTP proxy from the device",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("device_id") {
                    put("type", "string")
                    put("description", "Device serial number (optional)")
                }
            },
            required = listOf()
        )
    ) { request ->
        val deviceId = request.arguments["device_id"]?.jsonPrimitive?.contentOrNull
        logger.info("Tool called: remove_proxy")
        try {
            adbClient.removeProxy(deviceId)
            logger.info("Successfully removed proxy")
            CallToolResult(content = listOf(TextContent("Proxy removed")))
        } catch (e: Exception) {
            logger.error("Failed to remove proxy", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to remove proxy: ${e.message}"))
            )
        }
    }

    // Tool 12: List emulators
    logger.info("Registering tool: list_emulators")
    server.addTool(
        name = "list_emulators",
        description = "List available Android Virtual Devices (AVDs) that can be started"
    ) { request ->
        logger.info("Tool called: list_emulators")
        try {
            val emulators = adbClient.listEmulators()
            val text = if (emulators.isEmpty()) {
                "No emulators found. Create AVDs using Android Studio or avdmanager."
            } else {
                "Available emulators:\n" + emulators.joinToString("\n") { "- $it" }
            }
            logger.info("Found ${emulators.size} emulator(s)")
            CallToolResult(content = listOf(TextContent(text)))
        } catch (e: Exception) {
            logger.error("Failed to list emulators", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to list emulators: ${e.message}"))
            )
        }
    }

    // Tool 13: Start emulator
    logger.info("Registering tool: start_emulator")
    server.addTool(
        name = "start_emulator",
        description = "Start an Android emulator by AVD name. Emulator runs in background and may take 1-2 minutes to boot.",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("avd_name") {
                    put("type", "string")
                    put("description", "AVD name from list_emulators")
                }
                putJsonObject("no_window") {
                    put("type", "boolean")
                    put("description", "Start emulator without UI window (headless mode, optional, default false)")
                }
                putJsonObject("wipe_data") {
                    put("type", "boolean")
                    put("description", "Wipe user data before starting (optional, default false)")
                }
            },
            required = listOf("avd_name")
        )
    ) { request ->
        val avdName = request.arguments["avd_name"]?.jsonPrimitive?.contentOrNull
        val noWindow = request.arguments["no_window"]?.jsonPrimitive?.booleanOrNull ?: false
        val wipeData = request.arguments["wipe_data"]?.jsonPrimitive?.booleanOrNull ?: false
        logger.info("Tool called: start_emulator, avd=$avdName, noWindow=$noWindow, wipeData=$wipeData")
        try {
            val validatedAvdName = avdName ?: throw IllegalArgumentException("avd_name is required")
            adbClient.startEmulator(validatedAvdName, noWindow, wipeData)
            logger.info("Successfully started emulator: $validatedAvdName")
            CallToolResult(content = listOf(TextContent(
                "Emulator '$validatedAvdName' started in background. Use wait_for_emulator to wait for it to boot completely."
            )))
        } catch (e: Exception) {
            logger.error("Failed to start emulator", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed to start emulator: ${e.message}"))
            )
        }
    }

    // Tool 14: Wait for emulator boot
    logger.info("Registering tool: wait_for_emulator")
    server.addTool(
        name = "wait_for_emulator",
        description = "Wait for an emulator to boot completely. Returns device serial when ready.",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("timeout") {
                    put("type", "number")
                    put("description", "Maximum time to wait in seconds (optional, default 120)")
                }
            },
            required = listOf()
        )
    ) { request ->
        val timeout = request.arguments["timeout"]?.jsonPrimitive?.longOrNull ?: 120
        logger.info("Tool called: wait_for_emulator, timeout=$timeout")
        try {
            val deviceSerial = adbClient.waitForEmulatorBoot(timeout)
            logger.info("Emulator booted: $deviceSerial")
            CallToolResult(content = listOf(TextContent(
                "Emulator ready: $deviceSerial"
            )))
        } catch (e: Exception) {
            logger.error("Failed waiting for emulator", e)
            CallToolResult(
                isError = true,
                content = listOf(TextContent("Failed waiting for emulator: ${e.message}"))
            )
        }
    }

    return server
}

fun startMcpServerWithSSE(server: Server, port: Int = 8080) {
    logger.info("Starting embedded Netty server on localhost:$port with SSE transport")
    embeddedServer(Netty, host = "127.0.0.1", port = port) {
        // Install MCP server with SSE
        mcp { server }
    }.start(wait = true)
}
