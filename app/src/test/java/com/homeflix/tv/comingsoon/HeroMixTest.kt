package com.homeflix.tv.comingsoon

import com.homeflix.tv.presentation.ui.Tile
import com.homeflix.tv.presentation.ui.TileKind
import org.junit.Assert.assertEquals
import org.junit.Test

class HeroMixTest {
    private fun lib(n: Int) = Tile("hero$n", TileKind.MOVIE, n, title = "L$n", posterUrl = "p", backdropUrl = "b")
    private fun cs(n: Int, trailer: Boolean, art: Boolean = true) = Tile(
        "csmovie$n", TileKind.COMING, n, title = "C$n", posterUrl = "p", backdropUrl = if (art) "b" else "",
        previewUrl = if (trailer) "t" else null, comingKey = "movie:$n"
    )

    @Test fun comingSoonSlidesInBetweenTrailersFirst() {
        val out = ComingSoonHome.heroMix(
            (1..6).map(::lib),
            listOf(cs(1, trailer = false), cs(2, trailer = true), cs(3, trailer = true), cs(4, trailer = true), cs(5, true, art = false))
        )
        assertEquals(listOf("L1", "C2", "L2", "L3", "C3", "L4", "L5", "C4", "L6"), out.map { it.title })
        assertEquals("hero-csmovie2", out[1].key)
    }

    @Test fun noComingSoonLeavesTheBillboardAlone() {
        val l = (1..3).map(::lib)
        assertEquals(l, ComingSoonHome.heroMix(l, emptyList()))
        assertEquals(listOf("C1"), ComingSoonHome.heroMix(emptyList(), listOf(cs(1, false))).map { it.title })
    }
}
