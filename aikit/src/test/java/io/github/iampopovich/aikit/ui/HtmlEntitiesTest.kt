package io.github.iampopovich.aikit.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Ported from ECULense HtmlEntitiesTest. */
class HtmlEntitiesTest {
    @Test
    fun `named and numeric entities are decoded`() {
        assertEquals("> 105 °C & <ok> \"q\" — ✓", HtmlEntities.decode("&gt; 105 &deg;C &amp; &lt;ok&gt; &quot;q&quot; &mdash; &#10003;"))
        assertEquals("&unknown; stays", HtmlEntities.decode("&unknown; stays"))
    }

    @Test
    fun `an unfinished entity is held back while streaming so the text only grows`() {
        assertEquals("a ", HtmlEntities.decode("a &g", complete = false))
        assertEquals("a >", HtmlEntities.decode("a &gt;", complete = false))
        assertEquals("a &g", HtmlEntities.decode("a &g", complete = true))
    }
}
