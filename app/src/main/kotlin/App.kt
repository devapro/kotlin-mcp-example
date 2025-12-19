package io.github.devapro.app

import io.github.devapro.app.adb.AdbClient
import io.github.devapro.app.mcp.createMcpServer
import io.github.devapro.app.mcp.startMcpServerWithSSE
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("io.github.devapro.app.AppKt")

fun main() {
    logger.info("Initializing ADB MCP server application")

    // Create ADB client
    logger.debug("Creating ADB client")
    val adbClient = AdbClient()

    // Create MCP server with ADB tools
    logger.debug("Creating MCP server with ADB tools")
    val mcpServer = createMcpServer(adbClient)

    // Start MCP server with SSE transport
    logger.info("Starting MCP server on http://127.0.0.1:8080/sse")
    startMcpServerWithSSE(mcpServer, port = 8080)
}
