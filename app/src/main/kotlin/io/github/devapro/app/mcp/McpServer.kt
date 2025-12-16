package io.github.devapro.app.mcp

import io.github.devapro.app.moex.MoexClient
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.modelcontextprotocol.kotlin.sdk.*
import io.modelcontextprotocol.kotlin.sdk.server.*
import kotlinx.serialization.json.*
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("io.github.devapro.app.mcp.McpServer")

fun createMcpServer(moexClient: MoexClient): Server {
    logger.info("Creating MCP server with MOEX integration")
    val server = Server(
        serverInfo = Implementation(name = "moex-mcp-server", version = "1.0.0"),
        options = ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools(listChanged = null),
                logging = null,
                prompts = null,
                resources = null
            )
        )
    )

    // Tool 1: Get exchange rates
    logger.info("Registering tool: get_exchange_rates")
    server.addTool(
        name = "get_exchange_rates",
        description = "Get current exchange rates from CBRF (Central Bank of Russia)"
    ) { request ->
        logger.info("Tool called: get_exchange_rates")
        try {
            val response = moexClient.getExchangeRates()
            val usdIndex = response.cbrf.columns.indexOf("CBRF_USD_LAST")
            val usdRate = response.cbrf.data[0][usdIndex]

            logger.info("Successfully fetched exchange rates: USD = $usdRate")
            CallToolResult(
                content = listOf(
                    TextContent(text = "Current CBRF Exchange Rates:\nUSD: $usdRate")
                )
            )
        } catch (e: Exception) {
            logger.error("Failed to fetch exchange rates", e)
            CallToolResult(
                isError = true,
                content = listOf(
                    TextContent(text = "Failed to fetch exchange rates: ${e.message}")
                )
            )
        }
    }

    // Tool 2: Get stock price
    logger.info("Registering tool: get_stock_price")
    server.addTool(
        name = "get_stock_price",
        description = "Get current price of a specific stock from MOEX",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                putJsonObject("ticker") {
                    put("type", "string")
                    put("description", "Stock ticker symbol (e.g., GAZP, SBER)")
                }
            },
            required = listOf("ticker")
        )
    ) { request ->
        val ticker = request.arguments["ticker"]?.jsonPrimitive?.contentOrNull
        logger.info("Tool called: get_stock_price, ticker=$ticker")
        try {
            val tickerValue = ticker ?: throw IllegalArgumentException("ticker parameter is required")

            val response = moexClient.getStockPrice(tickerValue)
            val priceData = response.marketdata.data
                .filter { it.getOrNull(1) in listOf("TQBR", "TQTF") }
                .firstOrNull()

            val price = priceData?.getOrNull(12)

            if (price != null) {
                logger.info("Successfully fetched stock price: $tickerValue = $price")
                CallToolResult(
                    content = listOf(
                        TextContent(text = "Current price of $tickerValue: $price")
                    )
                )
            } else {
                logger.warn("No price data found for ticker: $tickerValue")
                CallToolResult(
                    isError = true,
                    content = listOf(
                        TextContent(text = "No price data found for ticker: $tickerValue")
                    )
                )
            }
        } catch (e: Exception) {
            logger.error("Failed to fetch stock price for ticker: $ticker", e)
            CallToolResult(
                isError = true,
                content = listOf(
                    TextContent(text = "Failed to fetch stock price: ${e.message}")
                )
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
