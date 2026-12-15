package com.deanxworld.domain

import com.deanxworld.domain.prophet.Decree
import com.deanxworld.domain.prophet.LocalProphetRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProphetParserTest {
    private val prophet = LocalProphetRepository()

    @Test fun `research decree finds the tech by name`() {
        val d = prophet.parse("Research steam power")
        assertTrue(d is Decree.Research)
        assertEquals("STEAM_POWER", (d as Decree.Research).techId)
    }

    @Test fun `a bare tech name is a research decree`() {
        assertTrue(prophet.parse("printing!") is Decree.Research)
    }

    @Test fun `longest tech name wins`() {
        val d = prophet.parse("study civil engineering") as Decree.Research
        assertEquals("CIVIL_ENGINEERING", d.techId)
    }

    @Test fun `unknown research topic is not understood`() {
        assertTrue(prophet.parse("Research warp drives") is Decree.Unknown)
    }

    @Test fun `build decree strips articles and capitalises`() {
        val d = prophet.parse("Build a great sanctuary.") as Decree.Build
        assertEquals("Sanctuary", d.structure)
    }

    @Test fun `build with no subject asks what to build`() {
        assertTrue(prophet.parse("build") is Decree.Unknown)
    }

    @Test fun `create decree picks form and topic`() {
        val d = prophet.parse("Write a poem about the first fire") as Decree.Create
        assertEquals("poem", d.form)
        assertEquals("the first fire", d.topic)
    }

    @Test fun `a form alone defaults the topic`() {
        val d = prophet.parse("compose a hymn") as Decree.Create
        assertEquals("hymn", d.form)
        assertEquals("the world", d.topic)
    }

    @Test fun `nonsense and empty text are not understood`() {
        assertTrue(prophet.parse("hello there") is Decree.Unknown)
        assertTrue(prophet.parse("   ") is Decree.Unknown)
    }
}
