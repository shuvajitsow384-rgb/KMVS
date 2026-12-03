package com.example.data.firestore

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FirestoreServiceAccountReaderTest {

    private fun generateTestRsaKeyPairAndPem(): Pair<java.security.PublicKey, String> {
        val gen = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val pair = gen.generateKeyPair()
        val encoded = Base64.getEncoder().encodeToString(pair.private.encoded)
        val pem = "-----BEGIN PRIVATE KEY-----\n$encoded\n-----END PRIVATE KEY-----\n"
        return pair.public to pem
    }

    @Test
    fun `parseServiceAccountJson parses valid key, redacts toString, and builds verifiable RS256 JWT`() {
        val (pubKey, pem) = generateTestRsaKeyPairAndPem()
        val rawJson = JSONObject().apply {
            put("type", "service_account")
            put("project_id", "amar-dukan-40808")
            put("private_key_id", "key-id-99")
            put("private_key", pem)
            put("client_email", "firebase-adminsdk-xyz@amar-dukan-40808.iam.gserviceaccount.com")
            put("token_uri", "https://oauth2.googleapis.com/token")
        }.toString()

        assertTrue(FirestoreServiceAccountReader.isServiceAccountJson(rawJson))
        val parsed = FirestoreServiceAccountReader.parseServiceAccountJson(rawJson)
        assertTrue(parsed.isSuccess)
        val creds = parsed.getOrThrow()
        assertEquals("amar-dukan-40808", creds.projectId)
        assertEquals("firebase-adminsdk-xyz@amar-dukan-40808.iam.gserviceaccount.com", creds.clientEmail)
        assertFalse(creds.toString().contains("BEGIN PRIVATE KEY"))
        assertTrue(creds.toString().contains("<redacted>"))

        val jwt = FirestoreServiceAccountReader.buildSignedJwtAssertion(creds, nowEpochSeconds = 1_700_000_000L)
        val parts = jwt.split(".")
        assertEquals(3, parts.size)

        val claimsJson = JSONObject(String(Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8))
        assertEquals(creds.clientEmail, claimsJson.getString("iss"))
        assertEquals("https://www.googleapis.com/auth/datastore", claimsJson.getString("scope"))
        assertEquals(1_700_000_000L, claimsJson.getLong("iat"))
        assertEquals(1_700_003_600L, claimsJson.getLong("exp"))

        val verifier = Signature.getInstance("SHA256withRSA").apply {
            initVerify(pubKey)
            update("${parts[0]}.${parts[1]}".toByteArray(Charsets.UTF_8))
        }
        assertTrue(verifier.verify(Base64.getUrlDecoder().decode(parts[2])))
    }

    @Test
    fun `parseServiceAccountJson rejects google-services json cleanly`() {
        val gsJson = """
            {
              "project_info": { "project_id": "amar-dukan-40808" },
              "client": []
            }
        """.trimIndent()
        assertFalse(FirestoreServiceAccountReader.isServiceAccountJson(gsJson))
        val res = FirestoreServiceAccountReader.parseServiceAccountJson(gsJson)
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message?.contains("Service Account", ignoreCase = true) == true)
    }

    @Test
    fun `decodeRestDocumentFields maps Firestore REST types into Product, Sale, and embedded SaleItems`() {
        val productFields = JSONObject(
            """
            {
              "nameEn": { "stringValue": "Tata Salt 1kg" },
              "category": { "stringValue": "Spices" },
              "sellingPrice": { "doubleValue": 28.0 },
              "currentStock": { "integerValue": "42" },
              "isOnlineVisible": { "booleanValue": true }
            }
            """.trimIndent()
        )
        val prodMap = FirestoreServiceAccountReader.decodeRestDocumentFields(productFields)
        val product = FirestoreDocMappers.mapToProduct("prod_1", prodMap)
        assertNotNull(product)
        assertEquals("Tata Salt 1kg", product!!.nameEn)
        assertEquals("Spices", product.category)
        assertEquals(28.0, product.sellingPrice, 0.001)
        assertEquals(42.0, product.currentStock, 0.001)
        assertTrue(product.isOnlineVisible)

        val saleFields = JSONObject(
            """
            {
              "totalAmount": { "doubleValue": 140.0 },
              "finalAmount": { "doubleValue": 140.0 },
              "paymentMode": { "stringValue": "CREDIT" },
              "datetime": { "timestampValue": "2026-11-29T12:00:00.123456Z" },
              "items": {
                "arrayValue": {
                  "values": [
                    {
                      "mapValue": {
                        "fields": {
                          "productId": { "stringValue": "prod_1" },
                          "productNameEn": { "stringValue": "Tata Salt 1kg" },
                          "quantity": { "integerValue": "5" },
                          "unitPrice": { "doubleValue": 28.0 }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent()
        )
        val saleMap = FirestoreServiceAccountReader.decodeRestDocumentFields(saleFields)
        val sale = FirestoreDocMappers.mapToSale("sale_9", saleMap)
        assertNotNull(sale)
        assertEquals("CREDIT", sale!!.paymentMode)
        assertTrue(sale.datetime > 1_700_000_000_000L)
        val embeddedItems = FirestoreDocMappers.extractEmbeddedSaleItemsFromMap(saleMap, sale.id)
        assertEquals(1, embeddedItems.size)
        assertEquals(5.0, embeddedItems[0].quantity, 0.001)
        assertEquals(140.0, embeddedItems[0].subtotal, 0.001)
    }
}
