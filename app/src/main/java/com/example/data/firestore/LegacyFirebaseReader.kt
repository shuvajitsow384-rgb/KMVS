package com.example.data.firestore

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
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
import com.example.data.model.Customer
import com.example.data.model.Expense
import com.example.util.CategoryPolicy
import com.example.util.FullStoreTransferBundle
import com.example.util.ProductRecoveryEngine
import com.example.util.TransferScopeSelection
import com.example.util.getDocumentTracked
import com.example.util.getQueryTracked
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class LegacyFirebaseConfig(
    val projectId: String = "",
    val apiKey: String = "",
    val applicationId: String = "",
    val webClientId: String = "",
    val databaseId: String = "(default)"
) {
    val isValidForConnect: Boolean
        get() = projectId.isNotBlank() && apiKey.isNotBlank() && applicationId.isNotBlank()
}

data class LegacyAuthAccount(
    val email: String,
    val displayName: String,
    val uid: String
)

/**
 * Isolated read-only connector for a previous Amar Dukan Firebase project.
 * Uses a temporary named [FirebaseApp] ("legacy_transfer_source") so the active store's
 * live session and listeners are never disrupted.
 */
object LegacyFirebaseReader {

    private const val TAG = "LegacyFirebaseReader"
    private const val LEGACY_APP_NAME = "legacy_transfer_source"

    fun parseGoogleServicesJson(
        rawJson: String,
        databaseIdOverride: String = "(default)"
    ): Result<LegacyFirebaseConfig> {
        return try {
            val root = JSONObject(rawJson.trim())
            val projectInfo = root.optJSONObject("project_info")
                ?: return Result.failure(IllegalArgumentException("Missing 'project_info' in google-services.json"))
            val projectId = projectInfo.optString("project_id").trim()
            if (projectId.isBlank()) {
                return Result.failure(IllegalArgumentException("Missing 'project_id' in google-services.json"))
            }

            val clients = root.optJSONArray("client")
            if (clients == null || clients.length() == 0) {
                return Result.failure(IllegalArgumentException("No 'client' entries found in google-services.json"))
            }

            var resolvedAppId = ""
            var resolvedApiKey = ""
            var resolvedWebClientId = ""

            for (i in 0 until clients.length()) {
                val clientObj = clients.optJSONObject(i) ?: continue
                val appId = clientObj.optJSONObject("client_info")?.optString("mobilesdk_app_id")?.trim().orEmpty()
                if (resolvedAppId.isBlank() && appId.isNotBlank()) {
                    resolvedAppId = appId
                }

                val apiKeys = clientObj.optJSONArray("api_key")
                if (resolvedApiKey.isBlank() && apiKeys != null) {
                    for (k in 0 until apiKeys.length()) {
                        val key = apiKeys.optJSONObject(k)?.optString("current_key")?.trim().orEmpty()
                        if (key.isNotBlank()) {
                            resolvedApiKey = key
                            break
                        }
                    }
                }

                val oauthClients = clientObj.optJSONArray("oauth_client")
                if (resolvedWebClientId.isBlank() && oauthClients != null) {
                    for (o in 0 until oauthClients.length()) {
                        val oauth = oauthClients.optJSONObject(o) ?: continue
                        if (oauth.optInt("client_type", -1) == 3) {
                            val cid = oauth.optString("client_id").trim()
                            if (cid.isNotBlank()) {
                                resolvedWebClientId = cid
                                break
                            }
                        }
                    }
                }
            }

            if (resolvedAppId.isBlank() || resolvedApiKey.isBlank()) {
                return Result.failure(
                    IllegalArgumentException("Could not extract 'mobilesdk_app_id' or 'current_key' from google-services.json")
                )
            }

            Result.success(
                LegacyFirebaseConfig(
                    projectId = projectId,
                    apiKey = resolvedApiKey,
                    applicationId = resolvedAppId,
                    webClientId = resolvedWebClientId,
                    databaseId = databaseIdOverride.ifBlank { "(default)" }
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid google-services.json: ${e.message}", e))
        }
    }

    private fun getOrInitLegacyApp(context: Context, config: LegacyFirebaseConfig): FirebaseApp {
        val appContext = context.applicationContext
        val existing = FirebaseApp.getApps(appContext).firstOrNull { it.name == LEGACY_APP_NAME }
        if (existing != null) {
            val opts = existing.options
            if (opts.projectId == config.projectId.trim() &&
                opts.apiKey == config.apiKey.trim() &&
                opts.applicationId == config.applicationId.trim()
            ) {
                return existing
            }
            runCatching { existing.delete() }
        }

        val options = FirebaseOptions.Builder()
            .setProjectId(config.projectId.trim())
            .setApiKey(config.apiKey.trim())
            .setApplicationId(config.applicationId.trim())
            .build()
        return FirebaseApp.initializeApp(appContext, options, LEGACY_APP_NAME)
    }

    fun getCurrentSignedInAccount(context: Context, config: LegacyFirebaseConfig): LegacyAuthAccount? {
        return try {
            if (!config.isValidForConnect) return null
            val existing = FirebaseApp.getApps(context.applicationContext)
                .firstOrNull { it.name == LEGACY_APP_NAME } ?: return null
            val user = FirebaseAuth.getInstance(existing).currentUser ?: return null
            LegacyAuthAccount(
                email = user.email.orEmpty(),
                displayName = user.displayName.orEmpty().ifBlank { user.email.orEmpty() },
                uid = user.uid
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun signInWithGoogle(
        context: Context,
        config: LegacyFirebaseConfig
    ): Result<LegacyAuthAccount> = withContext(Dispatchers.IO) {
        if (!config.isValidForConnect) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter valid Project ID, Web API Key, and App ID first.")
            )
        }
        val webClientId = config.webClientId.trim()
        if (webClientId.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Web Client ID (OAuth client_type 3) is required to sign into the old Firebase project.")
            )
        }

        try {
            val legacyApp = getOrInitLegacyApp(context, config)
            val activity = context.findActivity()
                ?: return@withContext Result.failure(IllegalStateException("Google Sign-In requires an Activity context."))

            val credentialManager = CredentialManager.create(activity)
            val option = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()

            val response = withContext(Dispatchers.Main) {
                credentialManager.getCredential(context = activity, request = request)
            }
            val credential = response.credential
            val idToken = if (credential is CustomCredential && (
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL ||
                        credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL
                    )
            ) {
                GoogleIdTokenCredential.createFrom(credential.data).idToken
            } else {
                GoogleIdTokenCredential.createFrom(credential.data).idToken
            }

            val auth = FirebaseAuth.getInstance(legacyApp)
            val authResult = auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
            val fbUser = authResult.user
                ?: return@withContext Result.failure(IllegalStateException("Previous project sign-in returned no user."))

            Result.success(
                LegacyAuthAccount(
                    email = fbUser.email.orEmpty(),
                    displayName = fbUser.displayName.orEmpty().ifBlank { fbUser.email.orEmpty() },
                    uid = fbUser.uid
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Legacy Google sign-in cancelled by user", e)
            Result.failure(Exception("Sign-in cancelled. Tap 'Sign in to Old Project' to try again."))
        } catch (e: NoCredentialException) {
            Result.failure(Exception("No Google account found on this device for the old Firebase project."))
        } catch (e: GetCredentialException) {
            val raw = "${e.type} ${e.errorMessage ?: ""} ${e.message.orEmpty()}"
            val isDevConfigMismatch = raw.contains("28444") ||
                raw.contains("Developer console is not set up", ignoreCase = true) ||
                raw.contains("16") ||
                raw.contains("10") ||
                raw.contains("DEVELOPER_ERROR", ignoreCase = true)
            val hint = if (isDevConfigMismatch) {
                "Google Sign-In blocked ([28444] package/SHA-1 mismatch on '${config.projectId}'). Upload a Service Account JSON Key above (no SHA-1 needed), OR copy this app's Package Name & SHA-1 below into your old Firebase Console."
            } else {
                "Google Sign-In failed: ${e.errorMessage ?: e.message}"
            }
            Result.failure(Exception(hint, e))
        } catch (e: Exception) {
            Result.failure(Exception("Old Firebase Sign-In failed: ${e.message}", e))
        }
    }

    suspend fun fetchStoreBundle(
        context: Context,
        config: LegacyFirebaseConfig,
        scope: TransferScopeSelection,
        onProgress: (stage: String, fetchedCount: Int) -> Unit = { _, _ -> }
    ): Result<FullStoreTransferBundle> = withContext(Dispatchers.IO) {
        if (!config.isValidForConnect) {
            return@withContext Result.failure(
                IllegalArgumentException("Previous Firebase Project ID, API Key, and App ID are required.")
            )
        }
        if (!scope.hasAnySelected) {
            return@withContext Result.failure(
                IllegalArgumentException("Select at least one data category to transfer.")
            )
        }

        try {
            val legacyApp = getOrInitLegacyApp(context, config)
            val dbName = config.databaseId.trim()
            val firestore = if (dbName.isBlank() || dbName == "(default)") {
                FirebaseFirestore.getInstance(legacyApp)
            } else {
                FirebaseFirestore.getInstance(legacyApp, dbName)
            }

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

            suspend fun getDocsSafe(collectionName: String, required: Boolean = false) = try {
                firestore.collection(collectionName)
                    .getQueryTracked(context, "legacy:$collectionName", Source.DEFAULT)
                    .documents
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseFirestoreException) {
                when (e.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> {
                        if (required) {
                            throw IllegalStateException(
                                "Permission denied reading '$collectionName' from '${config.projectId}'. Use a Service Account Key or sign in with an authorized account.",
                                e
                            )
                        } else {
                            Log.w(TAG, "Skipping optional collection '$collectionName': PERMISSION_DENIED")
                            emptyList()
                        }
                    }
                    FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
                    FirebaseFirestoreException.Code.UNAVAILABLE -> {
                        throw IllegalStateException(
                            "Firebase daily Spark quota exceeded on '${config.projectId}' (${e.code}). Wait for the daily reset timer below (00:00 US Pacific) or extract offline via the Backup / Phone tab.",
                            e
                        )
                    }
                    else -> throw e
                }
            }

            val publicCatalogProducts = mutableListOf<Product>()
            var sampleProductKeys: List<String> = emptyList()

            if (scope.includeInventory) {
                onProgress("products", runningCount)
                val prodDocs = getDocsSafe("products", required = true)
                sampleProductKeys = FirestoreDocMappers.extractSampleProductFieldKeys(
                    prodDocs.mapNotNull { doc -> doc.data?.let { doc.id to it } }
                )
                prodDocs.mapNotNullTo(products) { FirestoreDocMappers.docToProduct(it) }
                runningCount += products.size

                onProgress("public_catalog", runningCount)
                val catalogDocs = getDocsSafe("public_catalog", required = false)
                catalogDocs.mapNotNullTo(publicCatalogProducts) { doc ->
                    doc.data?.let { FirestoreDocMappers.mapToPublicCatalogProduct(doc.id, it) }
                }

                onProgress("product_batches", runningCount)
                val batchDocs = getDocsSafe("product_batches", required = false)
                batchDocs.mapNotNullTo(batches) { FirestoreDocMappers.docToBatch(it) }
                runningCount += batches.size

                try {
                    val profileDoc = firestore.collection("store_settings")
                        .document("main_store_profile")
                        .getDocumentTracked(context, "legacy:store_settings/main_store_profile", Source.DEFAULT)
                    val rawCats = (profileDoc.get("productCategories") as? List<*>)
                        ?.mapNotNull { it?.toString()?.trim()?.takeIf { c -> c.isNotEmpty() } }
                        .orEmpty()
                    categories.addAll(rawCats)
                } catch (_: Exception) {
                }
            }

            if (scope.includeCustomersKhata) {
                onProgress("customers", runningCount)
                val custDocs = getDocsSafe("customers", required = true)
                custDocs.mapNotNullTo(customers) { FirestoreDocMappers.docToCustomer(it) }
                runningCount += customers.size
            }

            if (scope.includeSuppliersPurchasesExpenses) {
                onProgress("suppliers", runningCount)
                getDocsSafe("suppliers").mapNotNullTo(suppliers) { FirestoreDocMappers.docToSupplier(it) }
                runningCount += suppliers.size

                onProgress("purchases", runningCount)
                val purchaseDocs = getDocsSafe("purchases")
                for (doc in purchaseDocs) {
                    val purch = FirestoreDocMappers.docToPurchase(doc) ?: continue
                    purchases.add(purch)
                    purchaseItems.addAll(FirestoreDocMappers.extractEmbeddedPurchaseItems(doc, purch.id))
                }
                val embeddedPurchaseItemIds = purchaseItems.map { it.id }.toSet()
                getDocsSafe("purchase_items").mapNotNull { FirestoreDocMappers.docToPurchaseItem(it) }
                    .filterTo(purchaseItems) { it.id !in embeddedPurchaseItemIds }
                runningCount += purchases.size + purchaseItems.size

                onProgress("expenses", runningCount)
                getDocsSafe("expenses").mapNotNullTo(expenses) { FirestoreDocMappers.docToExpense(it) }
                getDocsSafe("stock_out_entries").mapNotNullTo(stockOuts) { FirestoreDocMappers.docToStockOut(it) }
                runningCount += expenses.size + stockOuts.size
            }

            if (scope.includeSalesHistoryLedger) {
                onProgress("sales", runningCount)
                val saleDocs = getDocsSafe("sales")
                for (doc in saleDocs) {
                    val sale = FirestoreDocMappers.docToSale(doc) ?: continue
                    sales.add(sale)
                    saleItems.addAll(FirestoreDocMappers.extractEmbeddedSaleItems(doc, sale.id))
                }
                getDocsSafe("sale_items").mapNotNullTo(saleItems) { FirestoreDocMappers.docToSaleItem(it) }
                runningCount += sales.size + saleItems.size

                onProgress("sales_returns", runningCount)
                getDocsSafe("sales_returns").mapNotNullTo(saleReturns) { FirestoreDocMappers.docToSaleReturn(it) }
                getDocsSafe("return_items").mapNotNullTo(returnItems) { FirestoreDocMappers.docToReturnItem(it) }
                runningCount += saleReturns.size + returnItems.size
            }

            if (scope.includeSalesHistoryLedger || scope.includeCustomersKhata || scope.includeSuppliersPurchasesExpenses) {
                onProgress("ledger_entries", runningCount)
                getDocsSafe("ledger_entries").mapNotNullTo(ledgerEntries) { FirestoreDocMappers.docToLedgerEntry(it) }
                if (ledgerEntries.isEmpty() && customers.isNotEmpty()) {
                    for (cust in customers) {
                        try {
                            val pubSnap = firestore.collection("customers")
                                .document(cust.id)
                                .collection("public_ledger")
                                .getQueryTracked(context, "legacy:public_ledger", Source.DEFAULT)
                            pubSnap.documents.mapNotNullTo(ledgerEntries) { doc ->
                                FirestoreDocMappers.docToLedgerEntry(doc)?.let { entry ->
                                    if (entry.partyId.isBlank()) entry.copy(partyId = cust.id, partyType = "CUSTOMER")
                                    else entry
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }
                }
                runningCount += ledgerEntries.size
            }

            val dedupedSaleItems = saleItems.distinctBy { it.id }
            val mergedCats = CategoryPolicy.deduplicateCaseInsensitive(
                categories + products.mapNotNull { it.category.trim().takeIf { c -> c.isNotEmpty() } }
            )

            val rawBundle = FullStoreTransferBundle(
                sourceLabel = "Firebase (${config.projectId})",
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
                saleItems = dedupedSaleItems,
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
            Log.e(TAG, "Failed fetching store bundle from legacy project '${config.projectId}'", e)
            Result.failure(e)
        }
    }

    fun cleanup(context: Context) {
        try {
            val appContext = context.applicationContext
            val existing = FirebaseApp.getApps(appContext).firstOrNull { it.name == LEGACY_APP_NAME }
            if (existing != null) {
                runCatching { FirebaseAuth.getInstance(existing).signOut() }
                runCatching { existing.delete() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Cleanup legacy FirebaseApp warning: ${e.message}")
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
