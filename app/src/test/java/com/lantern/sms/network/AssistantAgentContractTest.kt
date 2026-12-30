package com.lantern.sms.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantAgentContractTest {
    @Test fun toolCatalogIsBoundedAndSchemasRejectUnknownFields() {
        val tools = LlmValidation.buildAssistantToolsJson()
        assertEquals(8, tools.length())
        for (i in 0 until tools.length()) {
            val function = tools.getJSONObject(i).getJSONObject("function")
            val parameters = function.getJSONObject("parameters")
            assertFalse(parameters.optBoolean("additionalProperties", true))
            assertTrue(parameters.getJSONObject("properties").length() > 0)
            assertTrue(parameters.getJSONArray("required").length() > 0)
        }
    }

    @Test fun fallbackParserBlocksUnknownTools() {
        val parsed = JSONObject(
            com.lantern.sms.domain.AssistantToolExecutor.parseFallbackJson(
                "{\"message\":\"working\",\"tool_call\":{\"name\":\"delete_everything\",\"arguments\":{}}}",
                originIsOwnerCommand = true
            )
        )
        assertFalse(parsed.getJSONObject("tool_call").optBoolean("allowed", true))
    }

    @Test fun fallbackParserBlocksToolsFromUntrustedOrigin() {
        val parsed = JSONObject(
            com.lantern.sms.domain.AssistantToolExecutor.parseFallbackJson(
                "{\"tool_call\":{\"name\":\"send_sms\",\"arguments\":{\"to\":\"+1\",\"body\":\"hi\"}}}",
                originIsOwnerCommand = false
            )
        )
        assertFalse(parsed.getJSONObject("tool_call").optBoolean("allowed", true))
    }
}
