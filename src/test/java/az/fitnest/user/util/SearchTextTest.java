package az.fitnest.user.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class SearchTextTest {
    @Test
    void blankIsNoFilter() {
        assertNull(SearchText.likePattern(null));
        assertNull(SearchText.likePattern("   "));
    }

    @Test
    void foldsAzerbaijaniAndCase() {
        assertEquals("%ismayil%", SearchText.likePattern("İsmayıl"));
        assertEquals("%ismayil%", SearchText.likePattern("ISMAYIL"));
        assertEquals("%sac%", SearchText.likePattern("Saç"));
        assertEquals("%eouscg%", SearchText.likePattern("ƏÖÜŞÇĞ"));
    }

    @Test
    void trimsCollapsesAndCaps() {
        assertEquals("%a b%", SearchText.likePattern("  a   b "));
        assertEquals(102, SearchText.likePattern("x".repeat(150)).length());
    }

    @Test
    void escapesLikeWildcards() {
        assertEquals("%50\\%\\_\\\\%", SearchText.likePattern("50%_\\"));
    }
}
