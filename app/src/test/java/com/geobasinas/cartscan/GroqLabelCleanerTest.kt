package com.geobasinas.cartscan

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

class GroqLabelCleanerTest {
    private val reading = LabelReading(
        ParsedLabel("ΓAΛΑ", 490),
        listOf("ΓAΛΑ\nΤΙΜΗ ΚΙΛΟΥ 4.90", "ΑΞΙΑ 1.99 EUR"),
    )
    private val enabled = GroqSettings(enabled = true, apiKey = "example-test-key")

    @Test fun sendsRawTranscriptsAndRequestsStrictStructuredOutputForQwen() {
        val payload = GroqLabelCleaner().payload(DEFAULT_GROQ_MODEL, reading.transcripts)
        assertEquals("qwen/qwen3.8-27b", payload.getString("model"))
        assertEquals("none", payload.getString("reasoning_effort"))
        val format = payload.getJSONObject("response_format")
        assertEquals("json_schema", format.getString("type"))
        val config = format.getJSONObject("json_schema")
        assertTrue(config.getBoolean("strict"))
        val schema = config.getJSONObject("schema")
        assertFalse(schema.getBoolean("additionalProperties"))
        assertEquals("""["name","price"]""", schema.getJSONArray("required").toString())
        val fields = schema.getJSONObject("properties")
        assertEquals("string", fields.getJSONObject("name").getString("type"))
        assertEquals("""["number","null"]""", fields.getJSONObject("price").getJSONArray("type").toString())
        val user = payload.getJSONArray("messages").getJSONObject(1)
        assertEquals("user", user.getString("role"))
        assertEquals(JSONArray(reading.transcripts).toString(), user.getString("content"))
    }

    @Test fun cleansEvenWhenLocalOcrAlreadyHasANameAndPrice() {
        val cleaner = GroqLabelCleaner { key, payload ->
            assertEquals("example-test-key", key)
            assertFalse(payload.has("reasoning_effort"))
            assertEquals("openai/gpt-oss-20b", payload.getString("model"))
            reply("""{"name":"ΓΑΛΑ","price":1.99}""")
        }
        assertEquals(
            ParsedLabel("ΓΑΛΑ", 199),
            cleaner.clean(reading, GroqSettings(true, enabled.apiKey, "openai/gpt-oss-20b")),
        )
    }

    @Test fun nullPriceIsKeptForReviewInsteadOfUsingTheUncertainLocalPrice() {
        val cleaner = GroqLabelCleaner { _, _ -> reply("""{"name":"ΓΑΛΑ","price":null}""") }
        assertEquals(ParsedLabel("ΓΑΛΑ", null), cleaner.clean(reading, enabled))
    }

    @Test fun disabledMissingKeyOrBlankTranscriptDoNotMakeARequest() {
        val cleaner = GroqLabelCleaner { _, _ -> throw AssertionError("Unexpected request") }
        assertEquals(reading.local, cleaner.clean(reading, GroqSettings(apiKey = enabled.apiKey)))
        assertEquals(reading.local, cleaner.clean(reading, GroqSettings(enabled = true, apiKey = " ")))
        assertEquals(reading.local, cleaner.clean(reading.copy(transcripts = listOf(" ", "")), enabled))
    }

    @Test fun failedRequestsAndMalformedResponsesKeepTheLocalResult() {
        val bad = listOf(
            "not JSON",
            reply("""{"name":"ΓΑΛΑ"}"""),
            reply("""{"name":"ΓΑΛΑ","price":"1.99"}"""),
            reply("""{"name":"ΓΑΛΑ","price":1.999}"""),
            reply("""{"name":"ΓΑΛΑ","price":-1}"""),
            reply("""{"name":"ΓΑΛΑ","price":10000000}"""),
            reply("""{"name":"ΓΑΛΑ","price":2}""", finish = "length"),
        )
        for (response in bad) {
            assertEquals(reading.local, GroqLabelCleaner { _, _ -> response }.clean(reading, enabled))
        }
        val offline = GroqLabelCleaner { _, _ -> throw SocketTimeoutException() }
        assertEquals(reading.local, offline.clean(reading, enabled))
    }

    private fun reply(content: String, finish: String = "stop"): String =
        JSONObject().put("choices", JSONArray().put(JSONObject().put("finish_reason", finish)
            .put("message", JSONObject().put("content", content)))).toString()
}
