package com.example.kairo.domain

import com.example.kairo.data.Extras
import com.example.kairo.domain.model.Work
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class WorkJsonTest {
    /** The shape the iPhone saves and can read back: every field written, none required to be left out. */
    @Test fun `milestone steps keep the iPhone's shape`() {
        val cloud = """{"custom_1":{"priority":3,"steps":[{"id":"A-1","title":"Plan it out","done":false}]}}"""
        val work = Extras.json.decodeFromString<Map<String, Work>>(cloud)
        assertEquals(cloud, Extras.json.encodeToString(work))
    }
}
