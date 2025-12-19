# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

MCP1 is a **Model Context Protocol (MCP) server and client** implementation that provides real-time access to Moscow Exchange (MOEX) financial data. It's built as a Kotlin JVM multi-module Gradle project with two subprojects:

- `app` - Main MCP server application with MOEX API integration, plus a custom MCP client implementation (depends on `utils`)
- `utils` - Shared utilities module with kotlinx ecosystem dependencies

The MCP server runs on `http://localhost:8080/sse` using Server-Sent Events (SSE) transport and exposes financial data tools to LLM clients like Claude. The project also includes a custom MCP client that can connect to any MCP server using the SSE transport.

The project uses convention plugins in `buildSrc` to share common build logic across modules.

## Application Functionality

The MCP server (`io.github.devapro.app.AppKt`) provides two tools for accessing MOEX financial data:

### Tool 1: get_exchange_rates
- **Description**: Get current CBRF (Central Bank of Russia) exchange rates
- **API Endpoint**: `https://iss.moex.com/iss/statistics/engines/currency/markets/selt/rates.json`
- **Returns**: Current USD exchange rate from CBRF

### Tool 2: get_stock_price
- **Description**: Get current price of a specific stock from MOEX
- **Parameters**: `ticker` (string) - Stock ticker symbol (e.g., GAZP, SBER)
- **API Endpoint**: `https://iss.moex.com/iss/engines/stock/markets/shares/securities/{ticker}.json`
- **Returns**: Current price from TQBR or TQTF trading boards

## MCP Client

The project includes a custom MCP client implementation (`io.github.devapro.app.client` package) that can connect to any MCP server using SSE transport. The client provides a high-level API for:

- **Initializing connections** - Establish MCP protocol handshake with servers
- **Discovering tools** - List available tools from connected servers
- **Invoking tools** - Call tools with parameters and receive results
- **Transport abstraction** - Pluggable transport layer (currently SSE, easily extensible to stdio, HTTP, etc.)

### Client Architecture

The client is built with a layered architecture:

1. **Transport Layer** (`McpTransport` interface):
   - Abstracts communication mechanism (SSE, stdio, HTTP)
   - `SseTransport` - SSE implementation with automatic endpoint discovery
   - Handles request/response correlation and connection lifecycle

2. **Protocol Layer** (`McpClient` class):
   - High-level MCP protocol operations
   - JSON-RPC message handling
   - Tool discovery and invocation API

3. **Data Models** (`JsonRpc.kt`):
   - JSON-RPC 2.0 request/response structures
   - MCP-specific data classes (Tool, ClientInfo, etc.)

### Client Implementation Notes

- **JSON Configuration**: The client uses `Json { ignoreUnknownKeys = true }` to handle MCP protocol extensions and server-specific fields (like `_meta`)
- **Coroutine-based**: All operations are suspend functions using Kotlin coroutines for non-blocking I/O
- **Request Correlation**: `SseTransport` maintains a map of pending requests to correlate responses with their original requests
- **Connection Lifecycle**:
  - `initialize()` opens SSE connection and waits for message endpoint
  - `send()` posts requests and awaits responses via SSE stream
  - `close()` cleans up connections and pending requests
- **Error Handling**: JSON-RPC errors are converted to `McpException` with error codes and messages

### Using the MCP Client

```kotlin
// Create HTTP client with SSE support
val httpClient = HttpClient(CIO) {
    install(ContentNegotiation) { json() }
    install(SSE)
}

// Create SSE transport
val transport = SseTransport(
    httpClient = httpClient,
    baseUrl = "http://localhost:8080"
)

// Create MCP client
val client = McpClient(transport)

// Initialize connection
val initResult = client.initialize(
    clientInfo = ClientInfo(name = "my-client", version = "1.0.0")
)

// List available tools
val tools = client.listTools()

// Call a tool
val result = client.callTool(
    toolName = "get_stock_price",
    arguments = mapOf("ticker" to "GAZP")
)

// Cleanup
client.close()
httpClient.close()
```

See `ExampleClient.kt` for a complete working example.

## Build Commands

All commands use the Gradle Wrapper (`./gradlew`):

```bash
./gradlew run          # Build and run the MCP server
./gradlew build        # Build all modules
./gradlew check        # Run all checks including tests
./gradlew test         # Run tests only
./gradlew clean        # Clean all build outputs
```

### Running the MCP Client Example

To test the MCP client against the server:

1. **Start the MCP server** (in one terminal):
   ```bash
   ./gradlew run
   ```

2. **Run the example client** (in another terminal):
   ```bash
   ./gradlew run --args="io.github.devapro.app.client.ExampleClientKt"
   ```

   Or compile and run directly:
   ```bash
   ./gradlew build
   java -cp "app/build/libs/app.jar:app/build/install/app/lib/*" io.github.devapro.app.client.ExampleClientKt
   ```

The example client will connect to the server, list available tools, and call both `get_exchange_rates` and `get_stock_price` tools.

### Running Tests

To run a single test class:
```bash
./gradlew :utils:test --tests "io.github.devapro.utils.PrinterTest"
```

To run a single test method:
```bash
./gradlew :utils:test --tests "io.github.devapro.utils.PrinterTest.testMessage"
```

## Architecture

### Multi-Module Structure

The project follows Gradle's multi-module pattern with dependency flow: `app` → `utils`

- **app module** (`app/`): Contains both MCP server and client implementations:

  **Server components:**
  - `App.kt` - Entry point that initializes HTTP client, MOEX client, and starts MCP server
  - `mcp/McpServer.kt` - MCP server configuration with tool definitions and SSE transport
  - `moex/MoexClient.kt` - HTTP client for MOEX ISS API with JSON serialization

  **Client components:**
  - `client/McpTransport.kt` - Transport layer interface for MCP communication
  - `client/SseTransport.kt` - SSE transport implementation with endpoint discovery
  - `client/JsonRpc.kt` - JSON-RPC 2.0 data structures
  - `client/McpClient.kt` - High-level MCP client API
  - `client/ExampleClient.kt` - Example usage demonstrating client capabilities

- **utils module** (`utils/`): Reusable components with kotlinx dependencies:
  - `Printer` class with coroutine-based message printing
  - Uses kotlinx-datetime, kotlinx-serialization, kotlinx-coroutines

### Convention Plugins

Shared build configuration is extracted to `buildSrc/src/main/kotlin/kotlin-jvm.gradle.kts`:
- Configures Kotlin JVM with Java 21 toolchain
- Sets up JUnit Platform for testing
- Configures test logging for all modules

Both `app` and `utils` apply this convention plugin via `id("buildsrc.convention.kotlin-jvm")`.

### Dependency Management

Dependencies are centralized in `gradle/libs.versions.toml`:

**Core Dependencies:**
- Kotlin 2.2.21
- kotlinx-datetime 0.7.1
- kotlinx-serialization-json 1.9.0
- kotlinx-coroutines-core 1.10.2

**MCP Server:**
- MCP Kotlin SDK 0.6.0 (`io.modelcontextprotocol:kotlin-sdk`)

**HTTP Server & Client (Ktor 3.0.3):**
- Server: ktor-server-core, ktor-server-netty, ktor-server-cors, ktor-server-content-negotiation
- Client: ktor-client-core (includes SSE support), ktor-client-cio, ktor-client-content-negotiation
- Serialization: ktor-serialization-kotlinx-json
- Note: SSE (Server-Sent Events) support is built into ktor-client-core, no separate dependency required

**Bundles:**
- `kotlinxEcosystem` - datetime, serialization, coroutines (used in `utils` module)
- `ktorServer` - all Ktor server components (used in `app` module)
- `ktorClient` - all Ktor client components (used in `app` module)

### Package Structure

```
io.github.devapro
├── app
│   ├── AppKt (main function - starts MCP server)
│   ├── client
│   │   ├── ExampleClient.kt (example MCP client usage)
│   │   ├── JsonRpc.kt (JSON-RPC data structures)
│   │   ├── McpClient.kt (high-level MCP client API)
│   │   ├── McpTransport.kt (transport layer interface)
│   │   └── SseTransport.kt (SSE transport implementation)
│   ├── mcp
│   │   └── McpServer.kt (MCP server with tools)
│   └── moex
│       └── MoexClient.kt (MOEX API client)
└── utils
    └── Utilities.kt (Printer class)
```

### Testing

- **Framework**: Kotlin Test with JUnit Platform
- **Configuration**: Test logging enabled for PASSED, FAILED, SKIPPED events
- **Example tests** in `utils/src/test/kotlin/UtilitiesTest.kt`:
  - `testMessage()` - Tests Printer message property
  - `testSerialization()` - Tests JSON serialization consistency

### Build Optimizations

The project has build and configuration caching enabled in `gradle.properties` for faster builds:
- `org.gradle.caching=true` - Build cache for incremental builds
- `org.gradle.configuration-cache=true` - Configuration cache for parallel execution

## Connecting to the MCP Server

The server starts automatically when running `./gradlew run` and listens on:
```
http://localhost:8080/sse
```

### Connection Options

**Option 1: Using the included MCP client**
Run the example client (see "Running the MCP Client Example" above) to test the server locally. The example demonstrates initializing connections, listing tools, and calling them programmatically.

**Option 2: Using Claude Desktop**
Configure Claude Desktop to connect via stdio transport (SSE transport is not directly supported in Claude Desktop config). You would need to wrap the server startup in a stdio transport adapter.

**Option 3: Using other MCP clients**
Any MCP-compatible client can connect to the SSE endpoint. The server follows the MCP protocol specification:
- First SSE event contains the message endpoint URL (e.g., `/message?sessionId=...`)
- Clients POST JSON-RPC requests to that endpoint
- Responses are streamed back via the SSE connection

### SSE Transport Details

The MCP Kotlin SDK SSE transport uses a bidirectional communication pattern:
1. Client opens GET request to `/sse` to establish SSE stream
2. Server sends the message endpoint URL as the first event
3. Client POSTs JSON-RPC requests to the message endpoint
4. Server streams JSON-RPC responses back via SSE

The custom client implementation (`SseTransport.kt`) automatically handles this protocol, including endpoint discovery and request/response correlation.
