package com.newtube.mobile.ui.playback;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** YouTube vss-id to Lounge setSubtitlesTrack language conversion. */
public class CastCaptionLanguageTest {
    @Test
    public void extractsManualAndAutomaticCaptionLanguages() {
        assertEquals("en", CastPanel.castCaptionLanguageCode(".en", "English"));
        assertEquals("es-419", CastPanel.castCaptionLanguageCode("a.es-419", "Spanish"));
    }

    @Test
    public void usesOnlyCodeShapedFallbacks() {
        assertEquals("ca", CastPanel.castCaptionLanguageCode(null, "ca"));
        assertNull(CastPanel.castCaptionLanguageCode(null, "Català"));
        assertNull(CastPanel.castCaptionLanguageCode("track-1", "English"));
    }
}
