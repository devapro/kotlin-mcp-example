package io.github.devapro.app

import io.github.devapro.app.moex.MoexClient
import io.github.devapro.app.mcp.createMcpServer
import io.github.devapro.app.mcp.startMcpServerWithSSE
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("io.github.devapro.app.AppKt")

fun main() {
    logger.info("Initializing MCP server application")

    // Create HTTP client for MOEX API
    logger.debug("Creating HTTP client for MOEX API")
    val httpClient = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                isLenient = true
            })
        }
    }

    // Create MOEX client
    logger.debug("Creating MOEX client")
    val moexClient = MoexClient(httpClient)

    // Create MCP server with tools
    logger.debug("Creating MCP server with tools")
    val mcpServer = createMcpServer(moexClient)

    // Start MCP server with SSE transport
    logger.info("Starting MCP server on http://localhost:8080/sse")
    startMcpServerWithSSE(mcpServer, port = 8080)
}
