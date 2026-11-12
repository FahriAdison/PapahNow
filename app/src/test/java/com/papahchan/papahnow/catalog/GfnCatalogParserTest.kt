package com.papahchan.papahnow.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GfnCatalogParserTest {
    @Test
    fun parsesGameArtControlsAndFeatureTagsFromGraphQlResponse() {
        val page = GfnCatalogParser.parse(
            """
            {
              "data": {
                "apps": {
                  "numberReturned": 1,
                  "numberSupported": 1,
                  "pageInfo": {"hasNextPage": true, "endCursor": "cursor-2", "totalCount": 2},
                  "items": [{
                    "id": "game-1",
                    "title": "Real GFN Game",
                    "genres": ["CO-OP"],
                    "supportedControls": ["GAMEPAD", "KEYBOARD", "MOUSE"],
                    "images": {"GAME_BOX_ART": "https://img.nvidia.com/game.jpg"},
                    "variants": [{
                      "supportedControls": ["TOUCH"],
                      "gfn": {"features": [
                        {"__typename": "GfnSubscriptionFeatureValue", "key": "RTX_ENABLED", "value": "true"}
                      ]}
                    }],
                    "gfn": {"catalogSkuStrings": {"SKU_BASED_TAG": ["FREE_TO_PLAY"]}}
                  }]
                }
              }
            }
            """.trimIndent()
        )

        val game = page.games.single()
        assertEquals(2, page.totalCount)
        assertEquals("cursor-2", page.nextCursor)
        assertEquals("Real GFN Game", game.title)
        assertEquals("https://img.nvidia.com/game.jpg", game.artworkUrl)
        assertEquals("Controller + Touch + Keyboard/mouse", game.inputLabel)
        assertTrue(game.rtxSupported)
        assertTrue(game.coOpSupported)
        assertTrue(game.freeToPlay)
    }

    @Test
    fun doesNotInventOptionalMetadataWhenApiOmitsIt() {
        val page = GfnCatalogParser.parse(
            """
            {"data":{"apps":{"numberSupported":1,"pageInfo":{"hasNextPage":false,"totalCount":1},"items":[
              {"id":"game-2","title":"Another Game","supportedControls":["MOUSE","KEYBOARD"],"images":{"TV_BANNER":"https://img.nvidia.com/banner.jpg"},"genres":["ACTION"],"variants":[],"gfn":{"catalogSkuStrings":{"SKU_BASED_TAG":null}}}
            ]}}}
            """.trimIndent()
        )

        val game = page.games.single()
        assertEquals("Keyboard/mouse", game.inputLabel)
        assertEquals("https://img.nvidia.com/banner.jpg", game.artworkUrl)
        assertFalse(game.rtxSupported)
        assertFalse(game.coOpSupported)
        assertFalse(game.freeToPlay)
        assertNull(page.nextCursor)
    }

    @Test
    fun parsesEmptyCatalogAsAnEmptyPage() {
        val page = GfnCatalogParser.parse(
            """{"data":{"apps":{"numberSupported":0,"pageInfo":{"hasNextPage":false,"totalCount":0},"items":[]}}}"""
        )

        assertTrue(page.games.isEmpty())
        assertEquals(0, page.totalCount)
        assertNull(page.nextCursor)
    }

    @Test(expected = GfnCatalogException::class)
    fun reportsGraphQlErrorsWithoutReturningMockData() {
        GfnCatalogParser.parse("""{"errors":[{"message":"Forbidden"}],"data":{"apps":null}}""")
    }
}
