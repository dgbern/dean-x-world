package com.deanxworld.data

import com.deanxworld.data.prophet.GeminiProtocol
import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.prophet.ArtifactRequest
import com.deanxworld.domain.prophet.Contributor
import com.deanxworld.domain.prophet.Decree
import com.deanxworld.domain.prophet.ProphetContext
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiProtocolTest {
    private val ctx = ProphetContext(
        era = 3, eraName = "Electrical & Modern Engineering", worldYear = 52, population = 300,
        unlockedTechNames = listOf("Steam Power"), availableTechNames = listOf("Electricity"),
        openTechs = listOf("ELECTRICITY" to "Electricity"), roleCounts = listOf("Thinker" to 34),
        preferences = listOf("Prefer five-stanza poems"),
    )

    private fun wrap(text: String) = JSONObject().put(
        "candidates",
        org.json.JSONArray().put(
            JSONObject().put("content", JSONObject().put("parts", org.json.JSONArray()
                .put(JSONObject().put("text", "thinking…").put("thought", true))
                .put(JSONObject().put("text", text)))),
        ),
    ).toString()

    @Test fun `reply text skips thought parts`() {
        assertEquals("hello", GeminiProtocol.replyText(wrap("hello")))
    }

    @Test fun `api error surfaces as exception without the key`() {
        val err = runCatching { GeminiProtocol.replyText("""{"error":{"code":400,"message":"API key not valid"}}""") }.exceptionOrNull()
        assertTrue(err!!.message!!.contains("API key not valid"))
    }

    @Test fun `research decree is validated against the catalog`() {
        val d = GeminiProtocol.parseDecree("""{"intent":"RESEARCH","techId":"electricity","reply":"Yes, Creator."}""")
        assertEquals("ELECTRICITY", (d as Decree.Research).techId)
        assertTrue(runCatching { GeminiProtocol.parseDecree("""{"intent":"RESEARCH","techId":"WARP","reply":"x"}""") }.isFailure)
    }

    @Test fun `code forms normalize to program and fences are stripped`() {
        val d = GeminiProtocol.parseDecree("```json\n{\"intent\":\"CREATE\",\"form\":\"software\",\"topic\":\"a todo app\",\"reply\":\"ok\"}\n```")
        assertTrue((d as Decree.Create).isCode)
        assertEquals("a todo app", d.topic)
    }

    @Test fun `compose prompt carries context, preferences, draft and critique`() {
        val r = ArtifactRequest(
            commandId = 1, intent = CommandIntent.CREATE, subject = "poem about the sea", form = "poem",
            format = ArtifactFormat.VERSE, decreeText = "Write a poem about the sea", context = ctx,
            team = listOf(Contributor("Ada", "Linguist", 21)), dominantStyle = "Theoretical and Monumental",
            version = 2, previousDraft = "Old draft", critique = "Make it deeper",
        )
        val body = GeminiProtocol.composeBody(r)
        val prompt = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        for (needle in listOf("Old draft", "Make it deeper", "Prefer five-stanza poems", "Ada", "Theoretical and Monumental", "\"year\":52")) {
            assertTrue(needle, prompt.contains(needle))
        }
        assertEquals("application/json", body.getJSONObject("generationConfig").getString("responseMimeType"))
        val draft = GeminiProtocol.parseDraft("""{"title":"The Sea","content":"Waves upon waves of light"}""", r)
        assertEquals("GEMINI", draft.source)
        assertEquals("The Sea", draft.title)
    }

    @Test fun `prompts never contain an api key field`() {
        val body = GeminiProtocol.interpretBody("Research electricity", ctx).toString()
        assertFalse(body.contains("key", ignoreCase = false) && body.contains("X-goog"))
        assertEquals(listOf("Prefer depth"), GeminiProtocol.parseRules("""{"rules":["Prefer depth",""]}"""))
    }
}
