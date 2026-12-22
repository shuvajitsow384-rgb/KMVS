package com.example.data.firestore

import android.util.Log
import com.example.data.model.Customer
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.StockOutEntry
import com.example.data.model.Supplier
import com.example.util.CategoryPolicy
import com.example.util.FirestoreReadTelemetry
import com.example.util.FullStoreTransferBundle
import com.example.util.ProductRecoveryEngine
import com.example.util.TransferScopeSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.util.concurrent.TimeUnit

data class ServiceAccountSummary(
    val projectId: String,
    val clientEmail: String
)

data class ServiceAccountCredentials(
    val projectId: String,
    val clientEmail: String,
    val privateKeyId: String,
    val privateKeyPem: String,
    val tokenUri: String = DEFAULT_TOKEN_URI
) {
    fun toSummary(): ServiceAccountSummary = ServiceAccountSummary(
        projectId = projectId,
        clientEmail = clientEmail
    )

    override fun toString(): String =
        "ServiceAccountCredentials(projectId=$projectId, clientEmail=$clientEmail, privateKeyId=$privateKeyId, privateKeyPem=<redacted>)"

    companion object {
        const val DEFAULT_TOKEN_URI = "https://oauth2.googleapis.com/token"
    }
}

/**
 * Isolated Firestore REST API v1 reader authenticated with a Firebase Service Account JSON key.
 * Keeps private key strictly in memory and never persists it to disk or Firebase.
 */
object FirestoreServiceAccountReader {

    private const val TAG = "ServiceAccountReader"
    private const val DATASTORE_SCOPE = "https://www.googleapis.com/auth/datastore"
    private const val FIRESTORE_BASE = "https://firestore.googleapis.com/v1"

    private val defaultHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun isServiceAccountJson(rawJson: String): Boolean {
        return try {
            JSONObject(rawJson.trim()).optString("type").trim() == "service_account"
        } catch (_: Exception) {
            false
        }
    }

    fun parseServiceAccountJson(rawJson: String): Result<ServiceAccountCredentials> {
        return try {
            val root = JSONObject(rawJson.trim())
            val type = root.optString("type").trim()
            if (type != "service_account") {
                return Result.failure(
                    IllegalArgumentException(
                        "Not a Firebase Service Account key (expected \"type\": \"service_account\"). Generate one from Firebase Console → Project Settings → Service Accounts."
                    )
                )
            }
            val projectId = root.optString("project_id").trim()
            val clientEmail = root.optString("client_email").trim()
            val privateKeyId = root.optString("private_key_id").trim()
            val privateKeyPem = root.optString("private_key").replace("\\n", "\n").trim()
            val tokenUri = root.optString("token_uri").trim()
                .ifBlank { ServiceAccountCredentials.DEFAULT_TOKEN_URI }

            if (projectId.isBlank() || clientEmail.isBlank() || privateKeyPem.isBlank()) {
                return Result.failure(
                    IllegalArgumentException("Service Account JSON is missing project_id, client_email, or private_key.")
                )
            }

            // Validate RSA key format immediately so invalid keys fail early without storing garbage
            decodeRsaPrivateKey(privateKeyPem)

            Result.success(
                ServiceAccountCredentials(
                    projectId = projectId,
                    clientEmail = clientEmail,
                    privateKeyId = privateKeyId,
                    privateKeyPem = privateKeyPem,
                    tokenUri = tokenUri
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalArgumentException("Invalid Service Account JSON key: ${e.message}", e)
            )
        }
    }

    fun buildSignedJwtAssertion(
        creds: ServiceAccountCredentials,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ): String {
        val headerObj = JSONObject().apply {
            put("alg", "RS256")
            put("typ", "JWT")
            if (creds.privateKeyId.isNotBlank()) {
                put("kid", creds.privateKeyId)
            }
        }
        val claimsObj = JSONObject().apply {
            put("iss", creds.clientEmail)
            put("scope", DATASTORE_SCOPE)
            put("aud", creds.tokenUri)
            put("iat", nowEpochSeconds)
            put("exp", nowEpochSeconds + 3600L)
        }
        val encodedHeader = base64UrlEncode(headerObj.toString().toByteArray(Charsets.UTF_8))
        val encodedClaims = base64UrlEncode(claimsObj.toString().toByteArray(Charsets.UTF_8))
        val signingInput = "$encodedHeader.$encodedClaims"

        val signatureBytes = Signature.getInstance("SHA256withRSA").run {
            initSign(decodeRsaPrivateKey(creds.privateKeyPem))
            update(signingInput.toByteArray(Charsets.UTF_8))
            sign()
        }
        val encodedSignature = base64UrlEncode(signatureBytes)
        return "$signingInput.$encodedSignature"
    }

    suspend fun fetchStoreBundle(
        creds: ServiceAccountCredentials,
        databaseIdOverride: String = "(default)",
        scope: TransferScopeSelection = TransferScopeSelection(),
        httpClient: OkHttpClient = defaultHttpClient,
        onProgress: (stage: String, fetchedCount: Int) -> Unit = { _, _ -> }
    ): Result<FullStoreTransferBundle> = withContext(Dispatchers.IO) {
        if (!scope.hasAnySelected) {
            return@withContext Result.failure(
                IllegalArgumentException("Select at least one data category to transfer.")
            )
        }

        try {
            onProgress("authenticating", 0)
            val accessToken = exchangeAccessToken(creds, httpClient)
            val dbId = databaseIdOverride.trim().ifBlank { "(default)" }
            val projectId = creds.projectId.trim()

            var runningCount = 0
            val products = mutableListOf<Product>()
            val batches = mutableListOf<ProductBatch>()
            val categories = mutableListOf<String>()
            val customers = mutableListOf<Customer>()
            val ledgerEntries = mutableListOf<LedgerEntry>()
            val suppliers = mutableListOf<Supplier>()
            val purchases = mutableListOf<Purchase>()
            val purchaseItems = mutableListOf<PurchaseItem>()
            val sales = mutableListOf<Sale>()
            val saleItems = mutableListOf<SaleItem>()
            val saleReturns = mutableListOf<SaleReturn>()
            val returnItems = mutableListOf<ReturnItem>()
            val stockOuts = mutableListOf<StockOutEntry>()
            val expenses = mutableListOf<Expense>()

            val publicCatalogProducts = mutableListOf<Product>()
            var sampleProductKeys: List<String> = emptyList()

            if (scope.includeInventory) {
                onProgress("products", runningCount)
                val rawProdDocs = fetchCollectionDocuments(projectId, dbId, "products", accessToken, httpClient)
                sampleProductKeys = FirestoreDocMappers.extractSampleProductFieldKeys(rawProdDocs)
                rawProdDocs.mapNotNullTo(products) { (id, data) -> FirestoreDocMappers.mapToProduct(id, data) }
                runningCount += products.size

                onProgress("public_catalog", runningCount)
                runCatching {
                    fetchCollectionDocuments(projectId, dbId, "public_catalog", accessToken, httpClient)
                        .mapNotNullTo(publicCatalogProducts) { (id, data) ->
                            FirestoreDocMappers.mapToPublicCatalogProduct(id, data)
                        }
                }

                onProgress("product_batches", runningCount)
                fetchCollectionDocuments(projectId, dbId, "product_batches", accessToken, httpClient)
                    .mapNotNullTo(batches) { (id, data) -> FirestoreDocMappers.mapToBatch(id, data) }
                runningCount += batches.size

                val profile = fetchSingleDocument(
                    projectId, dbId, "store_settings/main_store_profile", accessToken, httpClient
                )
                val rawCats = (profile?.get("productCategories") as? List<*>)
                    ?.mapNotNull { it?.toString()?.trim()?.takeIf { c -> c.isNotEmpty() } }
                    .orEmpty()
                categories.addAll(rawCats)
            }

            if (scope.includeCustomersKhata) {
                onProgress("customers", runningCount)
                fetchCollectionDocuments(projectId, dbId, "customers", accessToken, httpClient)
                    .mapNotNullTo(customers) { (id, data) -> FirestoreDocMappers.mapToCustomer(id, data) }
                runningCount += customers.size
            }

            if (scope.includeSuppliersPurchasesExpenses) {
                onProgress("suppliers", runningCount)
                fetchCollectionDocuments(projectId, dbId, "suppliers", accessToken, httpClient)
                    .mapNotNullTo(suppliers) { (id, data) -> FirestoreDocMappers.mapToSupplier(id, data) }
                runningCount += suppliers.size

                onProgress("purchases", runningCount)
                val purchaseDocs = fetchCollectionDocuments(projectId, dbId, "purchases", accessToken, httpClient)
                for ((id, data) in purchaseDocs) {
                    val purch = FirestoreDocMappers.mapToPurchase(id, data) ?: continue
                    purchases.add(purch)
                    purchaseItems.addAll(FirestoreDocMappers.extractEmbeddedPurchaseItemsFromMap(data, purch.id))
                }
                val embeddedPurchaseItemIds = purchaseItems.map { it.id }.toSet()
                fetchCollectionDocuments(projectId, dbId, "purchase_items", accessToken, httpClient)
                    .mapNotNull { (id, data) -> FirestoreDocMappers.mapToPurchaseItem(id, data) }
                    .filterTo(purchaseItems) { it.id !in embeddedPurchaseItemIds }
                runningCount += purchases.size + purchaseItems.size

                onProgress("expenses", runningCount)
                fetchCollectionDocuments(projectId, dbId, "expenses", accessToken, httpClient)
                    .mapNotNullTo(expenses) { (id, data) -> FirestoreDocMappers.mapToExpense(id, data) }
                fetchCollectionDocuments(projectId, dbId, "stock_out_entries", accessToken, httpClient)
                    .mapNotNullTo(stockOuts) { (id, data) -> FirestoreDocMappers.mapToStockOut(id, data) }
                runningCount += expenses.size + stockOuts.size
            }

            if (scope.includeSalesHistoryLedger) {
                onProgress("sales", runningCount)
                val saleDocs = fetchCollectionDocuments(projectId, dbId, "sales", accessToken, httpClient)
                for ((id, data) in saleDocs) {
                    val sale = FirestoreDocMappers.mapToSale(id, data) ?: continue
                    sales.add(sale)
                    saleItems.addAll(FirestoreDocMappers.extractEmbeddedSaleItemsFromMap(data, sale.id))
                }
                fetchCollectionDocuments(projectId, dbId, "sale_items", accessToken, httpClient)
                    .mapNotNullTo(saleItems) { (id, data) ->
                        FirestoreDocMappers.mapToSaleItem(
                            fallbackId = id,
                            fallbackSaleId = data["saleId"]?.toString() ?: "",
                            data = data
                        )
                    }
                runningCount += sales.size + saleItems.size

                onProgress("sales_returns", runningCount)
                fetchCollectionDocuments(projectId, dbId, "sales_returns", accessToken, httpClient)
                    .mapNotNullTo(saleReturns) { (id, data) -> FirestoreDocMappers.mapToSaleReturn(id, data) }
                fetchCollectionDocuments(projectId, dbId, "return_items", accessToken, httpClient)
                    .mapNotNullTo(returnItems) { (id, data) -> FirestoreDocMappers.mapToReturnItem(id, data) }
                runningCount += saleReturns.size + returnItems.size
            }

            if (scope.includeSalesHistoryLedger || scope.includeCustomersKhata || scope.includeSuppliersPurchasesExpenses) {
                onProgress("ledger_entries", runningCount)
                fetchCollectionDocuments(projectId, dbId, "ledger_entries", accessToken, httpClient)
                    .mapNotNullTo(ledgerEntries) { (id, data) -> FirestoreDocMappers.mapToLedgerEntry(id, data) }
                if (ledgerEntries.isEmpty() && customers.isNotEmpty()) {
                    for (cust in customers) {
                        val subPath = "customers/${encodeSegment(cust.id)}/public_ledger"
                        fetchCollectionDocuments(projectId, dbId, subPath, accessToken, httpClient)
                            .mapNotNullTo(ledgerEntries) { (id, data) ->
                                FirestoreDocMappers.mapToLedgerEntry(id, data)?.let { entry ->
                                    if (entry.partyId.isBlank()) entry.copy(partyId = cust.id, partyType = "CUSTOMER")
                                    else entry
                                }
                            }
                    }
                }
                runningCount += ledgerEntries.size
            }

            val mergedCats = CategoryPolicy.deduplicateCaseInsensitive(
                categories + products.mapNotNull { it.category.trim().takeIf { c -> c.isNotEmpty() } }
            )

            val rawBundle = FullStoreTransferBundle(
                sourceLabel = "Firebase Service Key ($projectId)",
                exportedAtMs = System.currentTimeMillis(),
                formatVersion = 2,
                products = products,
                productBatches = batches,
                customers = customers,
                ledgerEntries = ledgerEntries.distinctBy { it.id },
                suppliers = suppliers,
                purchases = purchases,
                purchaseItems = purchaseItems.distinctBy { it.id },
                sales = sales,
                saleItems = saleItems.distinctBy { it.id },
                saleReturns = saleReturns,
                returnItems = returnItems.distinctBy { it.id },
                stockOutEntries = stockOuts,
                expenses = expenses,
                productCategories = mergedCats,
                sampleProductFieldKeys = sampleProductKeys
            )
            val (enrichedBundle, _) = ProductRecoveryEngine.enrichBundle(
                bundle = rawBundle,
                publicCatalogEntries = publicCatalogProducts
            )

            Result.success(enrichedBundle)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Service account Firestore read failed for '${creds.projectId}'", e)
            Result.failure(e)
        }
    }

    private fun exchangeAccessToken(
        creds: ServiceAccountCredentials,
        client: OkHttpClient
    ): String {
        val assertion = buildSignedJwtAssertion(creds)
        val body = FormBody.Builder()
            .add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer")
            .add("assertion", assertion)
            .build()
        val request = Request.Builder()
            .url(creds.tokenUri)
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errDetail = runCatching {
                    val json = JSONObject(rawBody)
                    json.optString("error_description").ifBlank { json.optString("error") }
                }.getOrNull().orEmpty().ifBlank { "HTTP ${response.code}" }
                throw IllegalStateException(
                    "Service account authentication failed ($errDetail). Check device time/internet and make sure this Service Account key is active in Firebase Console."
                )
            }
            val token = JSONObject(rawBody).optString("access_token").trim()
            if (token.isBlank()) {
                throw IllegalStateException("OAuth token response was missing access_token.")
            }
            return token
        }
    }

    private fun fetchSingleDocument(
        projectId: String,
        databaseId: String,
        documentPath: String,
        accessToken: String,
        client: OkHttpClient
    ): Map<String, Any?>? {
        val url = "$FIRESTORE_BASE/projects/${encodeSegment(projectId)}/databases/${encodeSegment(databaseId)}/documents/$documentPath"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return client.newCall(request).execute().use { response ->
            if (response.code == 404) {
                FirestoreReadTelemetry.recordGetDocumentLookupIfInitialized(
                    targetLabel = "sa:$documentPath",
                    billedReads = 1,
                    isFromCache = false
                )
                return@use null
            }
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                FirestoreReadTelemetry.recordGetDocumentLookupIfInitialized(
                    targetLabel = "sa:$documentPath",
                    billedReads = 0,
                    isFromCache = false
                )
                return@use null
            }
            FirestoreReadTelemetry.recordGetDocumentLookupIfInitialized(
                targetLabel = "sa:$documentPath",
                billedReads = 1,
                isFromCache = false
            )
            val docObj = JSONObject(rawBody)
            decodeRestDocumentFields(docObj.optJSONObject("fields"))
        }
    }

    private fun fetchCollectionDocuments(
        projectId: String,
        databaseId: String,
        collectionPath: String,
        accessToken: String,
        client: OkHttpClient
    ): List<Pair<String, Map<String, Any?>>> {
        val results = mutableListOf<Pair<String, Map<String, Any?>>>()
        var pageToken = ""

        while (true) {
            val baseUrl = "$FIRESTORE_BASE/projects/${encodeSegment(projectId)}/databases/${encodeSegment(databaseId)}/documents/$collectionPath?pageSize=300"
            val url = if (pageToken.isNotBlank()) {
                "$baseUrl&pageToken=${encodeSegment(pageToken)}"
            } else {
                baseUrl
            }
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (response.code == 404) return emptyList()
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = runCatching {
                        JSONObject(rawBody).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty().ifBlank { "HTTP ${response.code}" }
                    if (response.code == 429 ||
                        errMsg.contains("quota", ignoreCase = true) ||
                        errMsg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                        errMsg.contains("exceeded", ignoreCase = true)
                    ) {
                        throw IllegalStateException(
                            "Firebase daily Spark quota exceeded on '$projectId' (HTTP ${response.code}: $errMsg). Wait for the daily reset timer below (00:00 US Pacific) or import offline from your old app."
                        )
                    }
                    throw IllegalStateException("Failed reading '$collectionPath' from '$projectId': $errMsg")
                }

                val root = JSONObject(rawBody)
                val docs = root.optJSONArray("documents")
                FirestoreReadTelemetry.recordQueryGetIfInitialized(
                    targetLabel = "sa:$collectionPath",
                    billedReads = (docs?.length() ?: 0).coerceAtLeast(1),
                    isFromCache = false
                )
                if (docs != null) {
                    for (i in 0 until docs.length()) {
                        val docObj = docs.optJSONObject(i) ?: continue
                        val docId = extractDocumentId(docObj.optString("name"))
                        if (docId.isBlank()) continue
                        val fields = decodeRestDocumentFields(docObj.optJSONObject("fields"))
                        results.add(docId to fields)
                    }
                }
                pageToken = root.optString("nextPageToken").trim()
                if (pageToken.isBlank()) break
            }
        }
        return results
    }

    fun extractDocumentId(resourceName: String): String =
        resourceName.trim().substringAfterLast('/').trim()

    fun decodeRestDocumentFields(fieldsObj: JSONObject?): Map<String, Any?> {
        if (fieldsObj == null) return emptyMap()
        val map = linkedMapOf<String, Any?>()
        val keys = fieldsObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val valueObj = fieldsObj.optJSONObject(key)
            map[key] = if (valueObj != null) decodeRestValue(valueObj) else null
        }
        return map
    }

    fun decodeRestValue(valueObj: JSONObject): Any? {
        return when {
            valueObj.has("stringValue") -> valueObj.optString("stringValue")
            valueObj.has("integerValue") -> {
                val raw = valueObj.optString("integerValue")
                raw.toLongOrNull() ?: valueObj.optLong("integerValue")
            }
            valueObj.has("doubleValue") -> valueObj.optDouble("doubleValue")
            valueObj.has("booleanValue") -> valueObj.optBoolean("booleanValue")
            valueObj.has("timestampValue") -> valueObj.optString("timestampValue")
            valueObj.has("nullValue") -> null
            valueObj.has("referenceValue") -> valueObj.optString("referenceValue")
            valueObj.has("bytesValue") -> valueObj.optString("bytesValue")
            valueObj.has("arrayValue") -> {
                val values = valueObj.optJSONObject("arrayValue")?.optJSONArray("values") ?: JSONArray()
                val list = ArrayList<Any?>(values.length())
                for (i in 0 until values.length()) {
                    val elem = values.optJSONObject(i)
                    list.add(if (elem != null) decodeRestValue(elem) else null)
                }
                list
            }
            valueObj.has("mapValue") -> {
                decodeRestDocumentFields(valueObj.optJSONObject("mapValue")?.optJSONObject("fields"))
            }
            else -> null
        }
    }

    private fun decodeRsaPrivateKey(pem: String): PrivateKey {
        val cleaned = pem
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace(Regex("\\s+"), "")
        val keyBytes = base64Decode(cleaned)
        val spec = PKCS8EncodedKeySpec(keyBytes)
        return KeyFactory.getInstance("RSA").generatePrivate(spec)
    }

    private fun encodeSegment(segment: String): String =
        URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

    internal fun base64UrlEncode(data: ByteArray): String {
        val std = base64Encode(data)
        return std.replace('+', '-').replace('/', '_').trimEnd('=')
    }

    private fun base64Encode(data: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(alphabet[(triple ushr 18) and 0x3F])
            out.append(alphabet[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) alphabet[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) alphabet[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    private fun base64Decode(input: String): ByteArray {
        val clean = input.trimEnd('=')
        val lookup = IntArray(128) { -1 }
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        for (i in alphabet.indices) {
            lookup[alphabet[i].code] = i
        }
        val out = ByteArray((clean.length * 3) / 4)
        var outIdx = 0
        var buffer = 0
        var bitsLeft = 0
        for (ch in clean) {
            val code = ch.code
            if (code >= 128) throw IllegalArgumentException("Invalid Base64 character in private key")
            val val6 = lookup[code]
            if (val6 < 0) throw IllegalArgumentException("Invalid Base64 character '$ch' in private key")
            buffer = (buffer shl 6) or val6
            bitsLeft += 6
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                if (outIdx < out.size) {
                    out[outIdx++] = ((buffer shr bitsLeft) and 0xFF).toByte()
                }
            }
        }
        return if (outIdx == out.size) out else out.copyOf(outIdx)
    }
}
