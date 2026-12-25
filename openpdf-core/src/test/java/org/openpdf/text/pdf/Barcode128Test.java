package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class Barcode128Test {

    /**
     * Test that AI(11) Production date has correct length of 8 (2 for AI + 6 for YYMMDD).
     * This validates the fix for issue #1450.
     */
    @Test
    void testAI11ProductionDateLength() {
        Barcode128 barcode = new Barcode128();
        barcode.setCodeType(Barcode128.CODE128_UCC);
        
        // Valid AI(11) with 6 digits for date (YYMMDD format)
        // Total length should be 8: 2 (AI identifier "11") + 6 (date "240315")
        String validCode = "(11)240315";
        barcode.setCode(validCode);
        assertThat(barcode.getCode()).isNotNull();
        
        // Invalid AI(11) with incorrect length should throw exception
        String invalidCode = "(11)2403151"; // 7 digits instead of 6
        assertThrows(IllegalArgumentException.class, () -> {
            Barcode128 invalidBarcode = new Barcode128();
            invalidBarcode.setCodeType(Barcode128.CODE128_UCC);
            invalidBarcode.setCode(invalidCode);
        });
    }

    /**
     * Test that AI(12) Due date also has correct length of 8 (similar to AI(11)).
     */
    @Test
    void testAI12DueDateLength() {
        Barcode128 barcode = new Barcode128();
        barcode.setCodeType(Barcode128.CODE128_UCC);
        
        // Valid AI(12) with 6 digits for date (YYMMDD format)
        String validCode = "(12)240315";
        barcode.setCode(validCode);
        assertThat(barcode.getCode()).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "(03)09501101530003",
            "(16)261230",
            "(235)TPX-12345",
            "(242)123456",
            "(243)PCN-1",
            "(253)9501101530003ABC",
            "(255)9501101530003123",
            "(3941)0125",
            "(3952)000199",
            "(417)9501101530003",
            "(425)276",
            "(425)276356",
            "(427)MO",
            "(4307)DE",
            "(4309)02790858483015297971",
            "(4321)1",
            "(4324)2612311200",
            "(7003)2612311200",
            "(7006)261230",
            "(7040)1ABC",
            "(710)12345678",
            "(7230)EMABC",
            "(7250)19800101",
            "(7251)198001011230",
            "(7252)1",
            "(7258)1/2",
            "(8017)950110153000000123",
            "(8026)095011015300030102",
            "(8111)0050",
            "(8200)https://example.com",
    })
    void currentApplicationIdentifiersAreAcceptedAndPrinted(String code) {
        Barcode128 barcode = new Barcode128();
        barcode.setCodeType(Barcode128.CODE128_UCC);

        barcode.setCode(code);

        assertThat(Barcode128.getHumanReadableUCCEAN(barcode.getCode())).isEqualTo(code);
    }

    @ParameterizedTest
    @ValueSource(strings = {"(16)2612", "(4326)26123", "(7003)26123112", "(8017)95011015300000012"})
    void anElementStringOfTheWrongLengthIsRejected(String code) {
        Barcode128 barcode = new Barcode128();
        barcode.setCodeType(Barcode128.CODE128_UCC);

        assertThrows(IllegalArgumentException.class, () -> barcode.setCode(code));
    }

    @ParameterizedTest
    @CsvSource({
            // the length follows from the first two digits, no separator
            "(01)09501101530003(17)261231(10)ABC, 01095011015300031726123110ABC",
            "(3103)000500(410)9501101530003(16)261230, 3103000500410950110153000316261230",
            "(20)01(3603)000500(10)ABC, 2001360300050010ABC",
            // fixed length, but the reader needs the separator
            "(422)276(10)ABC, 422276~10ABC",
            "(7003)2612311200(10)ABC, 70032612311200~10ABC",
            "(8005)000199(01)09501101530003, 8005000199~0109501101530003",
            // variable length
            "(10)ABC(21)123, 10ABC~21123",
            "(30)5(37)12(10)ABC, 305~3712~10ABC",
            "(23)ABC(10)1, 23ABC~101",
            // no separator at the end
            "(01)09501101530003(422)276, 0109501101530003422276",
    })
    void separatorFollowsElementStringsWithoutAPredefinedLength(String code, String encoded) {
        Barcode128 barcode = new Barcode128();
        barcode.setCodeType(Barcode128.CODE128_UCC);

        barcode.setCode(code);

        assertThat(barcode.getCode().replace(Barcode128.FNC1, '~')).isEqualTo(encoded);
        assertThat(Barcode128.getHumanReadableUCCEAN(barcode.getCode())).isEqualTo(code);
    }

    @Test
    void aCodeWithoutParenthesesIsPrintedWithThem() {
        assertThat(Barcode128.getHumanReadableUCCEAN("010950110153000316261230"))
                .isEqualTo("(01)09501101530003(16)261230");
    }
}
