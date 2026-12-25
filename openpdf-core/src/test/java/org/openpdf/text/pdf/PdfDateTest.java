package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.xml.xmp.XmpWriter;

class PdfDateTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "D:199812231952-08'00'   | 1998-12-23T19:52-08:00",
            "D:199812231952+05'30'   | 1998-12-23T19:52+05:30",
            "D:199812231952Z00'00'   | 1998-12-23T19:52Z",
            "D:1998122319-08'00'     | 1998-12-23T19:00-08:00",
            "D:1998122319Z00'00'     | 1998-12-23T19:00Z",
            "D:199812231952+0530     | 1998-12-23T19:52+05:30",
            "D:19981223-08'00'       | 1998-12-23",
            "D:199812+05'30'         | 1998-12",
            "D:1998-08'00'           | 1998",
    })
    void w3cDateKeepsTheTimeZoneOfADateWithoutSeconds(String pdfDate, String w3cDate) {
        assertThat(PdfDate.getW3CDate(pdfDate)).isEqualTo(w3cDate);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "D:19981223195200-08'00' | 1998-12-23T19:52:00-08:00",
            "D:19981223195200-08'00  | 1998-12-23T19:52:00-08:00",
            "D:19981223195200+05'30' | 1998-12-23T19:52:00+05:30",
            "D:19981223195200+0530   | 1998-12-23T19:52:00+05:30",
            "D:19981223195200-08'    | 1998-12-23T19:52:00-08:00",
            "D:19981223195200-08     | 1998-12-23T19:52:00-08:00",
            "D:19981223195200Z       | 1998-12-23T19:52:00Z",
            "D:19981223195200Z00'00' | 1998-12-23T19:52:00Z",
            "D:19981223195200        | 1998-12-23T19:52:00Z",
            "19981223195200          | 1998-12-23T19:52:00Z",
            "D:199812231952          | 1998-12-23T19:52Z",
            "D:1998122319            | 1998-12-23T19:00Z",
            "D:19981223              | 1998-12-23",
            "D:199812                | 1998-12",
            "D:1998                  | 1998",
            "D:                      | 0000",
    })
    void w3cDateOfTheOtherForms(String pdfDate, String w3cDate) {
        assertThat(PdfDate.getW3CDate(pdfDate)).isEqualTo(w3cDate);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "D:19981223195200+0530   | 1998-12-23T14:22:00Z",
            "D:19981223195200-0330   | 1998-12-23T23:22:00Z",
            "D:199812231952+0530     | 1998-12-23T14:22:00Z",
            "D:19981223195200+05'30' | 1998-12-23T14:22:00Z",
            "D:19981223195200+05'30  | 1998-12-23T14:22:00Z",
            "D:19981223195200+05:30  | 1998-12-23T14:22:00Z",
            "D:19981223195200-03'30' | 1998-12-23T23:22:00Z",
            "D:19981223195200-08'    | 1998-12-24T03:52:00Z",
            "D:19981223195200-08     | 1998-12-24T03:52:00Z",
            "D:19981223195200Z       | 1998-12-23T19:52:00Z",
            "D:19981223195200Z00'00' | 1998-12-23T19:52:00Z",
    })
    void decodedDateHasTheMinutesOfTheTimeZone(String pdfDate, Instant instant) {
        assertThat(PdfDate.decode(pdfDate).toInstant()).isEqualTo(instant);
    }

    @Test
    void xmpMetadataHasAValidDateForACreationDateWithoutSeconds() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XmpWriter xmp = new XmpWriter(out, Map.of("CreationDate", "D:199812231952-08'00'"))) {
            assertThat(xmp).isNotNull();
        }

        assertThat(out.toString(StandardCharsets.UTF_8))
                .contains("<xmp:CreateDate>1998-12-23T19:52-08:00</xmp:CreateDate>");
    }
}
