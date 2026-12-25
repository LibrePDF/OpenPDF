package org.openpdf.text.factories;

import static org.openpdf.text.factories.RomanAlphabetFactory.getString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class RomanAlphabetFactoryTest {

    @Test
    void shouldGetRomanString() {
        for (int i = 1; i < 32000; i++) {
            assertNotNull(getString(i));
        }
    }

    @Test
    @Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void shouldGetStringOfLargestInteger() {
        assertEquals("fxshrxw", getString(Integer.MAX_VALUE));
    }

}
