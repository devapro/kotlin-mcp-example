package io.github.devapro.app.moex

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.request.*
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory

class MoexClient(private val httpClient: HttpClient) {
    private val logger = LoggerFactory.getLogger(MoexClient::class.java)

    suspend fun getExchangeRates(): ExchangeRatesResponse {
        logger.debug("Fetching exchange rates from MOEX")
        return httpClient.get("https://iss.moex.com/iss/statistics/engines/currency/markets/selt/rates.json?iss.meta=off")
            .body()
    }

    suspend fun getStockPrice(ticker: String): StockPriceResponse {
        logger.debug("Fetching stock price for ticker: $ticker")
        return httpClient.get("https://iss.moex.com/iss/engines/stock/markets/shares/securities/$ticker.json?iss.meta=off")
            .body()
    }
}

@Serializable
data class ExchangeRatesResponse(
    val cbrf: CbrfData
)

@Serializable
data class CbrfData(
    val columns: List<String>,
    val data: List<List<String?>>
)

@Serializable
data class StockPriceResponse(
    val marketdata: MarketData
)

@Serializable
data class MarketData(
    val columns: List<String>,
    val data: List<List<String?>>
)
