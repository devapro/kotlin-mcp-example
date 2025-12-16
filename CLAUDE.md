# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

MCP1 is a **Model Context Protocol (MCP) server** that provides real-time access to Moscow Exchange (MOEX) financial data. It's built as a Kotlin JVM multi-module Gradle project with two subprojects:

- `app` - Main MCP server application with MOEX API integration (depends on `utils`)
- `utils` - Shared utilities module with kotlinx ecosystem dependencies

The MCP server runs on `http://localhost:8080/sse` using Server-Sent Events (SSE) transport and exposes financial data tools to LLM clients like Claude.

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

## Build Commands

All commands use the Gradle Wrapper (`./gradlew`):

```bash
./gradlew run          # Build and run the application
./gradlew build        # Build all modules
./gradlew check        # Run all checks including tests
./gradlew test         # Run tests only
./gradlew clean        # Clean all build outputs
```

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

- **app module** (`app/`): MCP server implementation with three main components:
  - `App.kt` - Entry point that initializes HTTP client, MOEX client, and starts MCP server
  - `mcp/McpServer.kt` - MCP server configuration with tool definitions and SSE transport
  - `moex/MoexClient.kt` - HTTP client for MOEX ISS API with JSON serialization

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
- Client: ktor-client-core, ktor-client-cio, ktor-client-content-negotiation
- Serialization: ktor-serialization-kotlinx-json

**Bundles:**
- `kotlinxEcosystem` - datetime, serialization, coroutines (used in `utils` module)
- `ktorServer` - all Ktor server components (used in `app` module)
- `ktorClient` - all Ktor client components (used in `app` module)

### Package Structure

```
io.github.devapro
├── app
│   ├── AppKt (main function)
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

MCP clients (like Claude Desktop) can connect to this endpoint to access the financial data tools.
