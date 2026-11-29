package com.example.data.ai

import com.example.util.PnlSnapshot
import com.example.util.PnlTimeRange
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

sealed interface AiAdvisorUiState {
    data object Idle : AiAdvisorUiState
    data object Loading : AiAdvisorUiState
    data class Streaming(val partialText: String) : AiAdvisorUiState
    data class Success(val adviceText: String, val generatedAtMillis: Long) : AiAdvisorUiState
    data class Error(val message: String) : AiAdvisorUiState
}

class AiBusinessAdvisorService {

    private val model by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                temperature = 0.35f
                maxOutputTokens = 1400
            },
            systemInstruction = content {
                text(
                    "You are an expert retail shop profitability and inventory strategy advisor " +
                        "for an Indian kirana / variety store (Kali Mata Variety Store). " +
                        "Always give concise, numbers-backed, actionable bullet points covering: " +
                        "(1) Profitability & Margin Health, (2) Priority Stock Reorders & Slow-Moving/Loss Control, " +
                        "(3) Khata Credit & Cashflow Discipline, and (4) Top 2 Immediate Growth Hacks. " +
                        "Reference the actual ₹ figures and product names provided in the prompt. " +
                        "Do not invent products or numbers not present in the input."
                )
            }
        )
    }

    fun streamAdvice(
        snapshot: PnlSnapshot,
        period: PnlTimeRange,
        isBn: Boolean
    ): Flow<AiAdvisorUiState> = flow {
        emit(AiAdvisorUiState.Loading)
        val prompt = buildAdvisorPrompt(snapshot, period, isBn)
        val builder = StringBuilder()

        try {
            withTimeout(60_000L) {
                model.generateContentStream(prompt).collect { chunk ->
                    val chunkText = chunk.text
                    if (!chunkText.isNullOrEmpty()) {
                        builder.append(chunkText)
                        emit(AiAdvisorUiState.Streaming(builder.toString()))
                    }
                }
            }
            val finalOutput = builder.toString().trim()
            if (finalOutput.isBlank()) {
                emit(
                    AiAdvisorUiState.Error(
                        if (isBn) "AI থেকে কোনো উত্তর পাওয়া যায়নি। আবার চেষ্টা করুন।"
                        else "Gemini returned an empty response. Please try again."
                    )
                )
            } else {
                emit(AiAdvisorUiState.Success(finalOutput, System.currentTimeMillis()))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val detail = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            emit(
                AiAdvisorUiState.Error(
                    if (isBn) "AI পরামর্শ লোড করা যায়নি: $detail"
                    else "Unable to fetch AI advice: $detail"
                )
            )
        }
    }

    private fun buildAdvisorPrompt(
        snapshot: PnlSnapshot,
        period: PnlTimeRange,
        isBn: Boolean
    ): String {
        val topWinners = snapshot.biSummary.productAnalytics
            .sortedByDescending { it.netProfit }
            .take(5)
            .joinToString("\n") {
                "- ${it.name}: Sold ${"%.1f".format(it.qtySold)}, Revenue ₹${"%.0f".format(it.revenue)}, " +
                    "Net Profit ₹${"%.0f".format(it.netProfit)} (${"%.1f".format(it.marginPct)}% margin), Stock ${"%.1f".format(it.currentStock)}"
            }.ifBlank { "- None recorded in this period" }

        val slowOrLossItems = snapshot.biSummary.productAnalytics
            .filter { it.stockOutLoss > 0.0 || it.netProfit < 0.0 || (it.qtySold == 0.0 && it.currentStock > 0.0) }
            .sortedByDescending { it.stockOutLoss - it.netProfit }
            .take(5)
            .joinToString("\n") {
                "- ${it.name}: Sold ${"%.1f".format(it.qtySold)}, Stock Loss ₹${"%.0f".format(it.stockOutLoss)}, " +
                    "Net ₹${"%.0f".format(it.netProfit)}, Stock ${"%.1f".format(it.currentStock)}"
            }.ifBlank { "- No wastage or negative-margin products detected" }

        val lowStockList = snapshot.lowStockPreviewNames.take(6).joinToString(", ").ifBlank { "None" }
        val langNote = if (isBn) "Write the response in natural, clear Bengali (বাংলা) with ₹ amounts."
        else "Write the response in clear, crisp English with ₹ amounts."

        return """
            Analyze the live P&L & Inventory telemetry for period: ${period.enLabel}.
            $langNote

            FINANCIAL SUMMARY:
            - Total Sales Revenue: ₹${"%.2f".format(snapshot.totalRevenue)} (${snapshot.completedSalesCount} bills)
            - Cost of Goods Sold (COGS): ₹${"%.2f".format(snapshot.cogs)}
            - Gross Profit: ₹${"%.2f".format(snapshot.grossProfit)} (${"%.1f".format(snapshot.grossMarginPct)}% margin)
            - Shop Operating Expenses (excl. personal use): ₹${"%.2f".format(snapshot.shopExpensesTotal)} (${snapshot.shopExpenseRecordsCount} records)
            - Genuine Stock Loss (Damaged/Expired/Wastage): ₹${"%.2f".format(snapshot.stockLossTotal)}
            - Owner Personal Use (Drawings, not in P&L loss): ₹${"%.2f".format(snapshot.personalUseExpenseTotal + snapshot.personalUseStockOutTotal)}
            - NET PROFIT: ₹${"%.2f".format(snapshot.netProfit)} (${"%.1f".format(snapshot.netMarginPct)}% net margin)

            CHANNELS & PAYMENTS:
            - Online Store: ${snapshot.onlineOrdersCount} orders, ₹${"%.2f".format(snapshot.onlineRevenue)}
            - Walk-in / POS: ${snapshot.walkInOrdersCount} orders, ₹${"%.2f".format(snapshot.walkInRevenue)}
            - Cash Sales: ₹${"%.2f".format(snapshot.cashSales)} | UPI Digital: ₹${"%.2f".format(snapshot.upiSales)} | Credit Given: ₹${"%.2f".format(snapshot.creditSales)}
            - Khata Debt Repaid (this period): ₹${"%.2f".format(snapshot.khataRepaidInPeriod)}
            - Total Customer Receivables (Due): ₹${"%.2f".format(snapshot.customerReceivables)}
            - Total Supplier Payables: ₹${"%.2f".format(snapshot.supplierPayables)}

            INVENTORY & PAYROLL:
            - Inventory Valuation (Cost): ₹${"%.2f".format(snapshot.inventoryCostValuation)}
            - Low / Out of Stock Items (${snapshot.lowStockTotalCount} total, ${snapshot.outOfStockCount} out): $lowStockList (Est. Reorder Cost ₹${"%.2f".format(snapshot.estReorderCost)})
            - Monthly Staff Payroll Committed: ₹${"%.2f".format(snapshot.committedMonthlyPayroll)} | Outstanding Salary Owed: ₹${"%.2f".format(snapshot.outstandingSalaryOwed)}

            TOP PERFORMING PRODUCTS:
            $topWinners

            WASTAGE / SLOW MOVERS / NEGATIVE MARGIN:
            $slowOrLossItems
        """.trimIndent()
    }
}
