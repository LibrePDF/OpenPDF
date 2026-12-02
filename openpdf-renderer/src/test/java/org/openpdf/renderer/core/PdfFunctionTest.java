/*
 * Copyright 2026 the OpenPDF contributors.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 */
package org.openpdf.renderer.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;

class PdfFunctionTest {

    private static final PdfName FUNCTION = new PdfName("F");

    @Test
    void evaluatesExponentialFunction() throws Exception {
        PdfFunction linear = function("<< /FunctionType 2 /Domain [0 1] /C0 [0 10] /C1 [1 20] /N 1 >>");
        PdfFunction squared = function("<< /FunctionType 2 /Domain [0 1] /N 2 >>");

        assertThat(linear.outputs()).isEqualTo(2);
        assertThat(linear.evaluate(0.25f)).containsExactly(new float[]{0.25f, 12.5f}, within(1e-5f));
        assertThat(squared.evaluate(0.5f)).containsExactly(new float[]{0.25f}, within(1e-5f));
    }

    @Test
    void clipsToDomainAndRange() throws Exception {
        PdfFunction function = function(
                "<< /FunctionType 2 /Domain [0 1] /Range [0 0.75] /C0 [0] /C1 [1] /N 1 >>");

        assertThat(function.evaluate(-5f)).containsExactly(new float[]{0f}, within(1e-5f));
        assertThat(function.evaluate(5f)).containsExactly(new float[]{0.75f}, within(1e-5f));
        assertThat(function.evaluate(Float.NaN)).containsExactly(new float[]{0f}, within(1e-5f));
    }

    @Test
    void evaluatesStitchingFunction() throws Exception {
        PdfFunction function = function("<< /FunctionType 3 /Domain [0 1] /Bounds [0.5] /Encode [0 1 1 0]"
                + " /Functions [<< /FunctionType 2 /Domain [0 1] /C0 [0] /C1 [10] /N 1 >>"
                + " << /FunctionType 2 /Domain [0 1] /C0 [100] /C1 [200] /N 1 >>] >>");

        assertThat(function.evaluate(0.25f)).containsExactly(new float[]{5f}, within(1e-4f));
        // the second part is encoded backwards: 0.5 gives its end, 1 its start
        assertThat(function.evaluate(0.5f)).containsExactly(new float[]{200f}, within(1e-4f));
        assertThat(function.evaluate(1f)).containsExactly(new float[]{100f}, within(1e-4f));
    }

    @Test
    void evaluatesSampledFunctionWithInterpolation() throws Exception {
        PdfFunction function = function(stream(
                "/FunctionType 0 /Domain [0 1] /Size [3] /BitsPerSample 8 /Range [0 1 0 255] /Decode [0 1 0 255]",
                "\u0000\u0000ÿ\u0080\u0000ÿ"));

        assertThat(function.outputs()).isEqualTo(2);
        assertThat(function.evaluate(0f)).containsExactly(new float[]{0f, 0f}, within(1e-4f));
        assertThat(function.evaluate(0.5f)).containsExactly(new float[]{1f, 128f}, within(1e-4f));
        assertThat(function.evaluate(0.25f)).containsExactly(new float[]{0.5f, 64f}, within(1e-4f));
        assertThat(function.evaluate(1f)).containsExactly(new float[]{0f, 255f}, within(1e-4f));
    }

    @Test
    void combinesArrayOfFunctions() throws Exception {
        PdfFunction function = function("[<< /FunctionType 2 /Domain [0 1] /C0 [0] /C1 [1] /N 1 >>"
                + " << /FunctionType 2 /Domain [0 1] /C0 [1] /C1 [0] /N 1 >>]");

        assertThat(function.evaluate(0.25f)).containsExactly(new float[]{0.25f, 0.75f}, within(1e-5f));
    }

    @Test
    void refusesSampledFunctionWithoutTheDataForItsSize() throws Exception {
        assertThat(function(stream(
                "/FunctionType 0 /Domain [0 1] /Size [2000000000] /BitsPerSample 32 /Range [0 1 0 1 0 1]",
                "abc"))).isNull();
        assertThat(function(stream(
                "/FunctionType 0 /Domain [0 1] /Size [3] /BitsPerSample 8 /Range [0 1]", "ab"))).isNull();
        assertThat(function(stream(
                "/FunctionType 0 /Domain [0 1] /Size [2] /BitsPerSample 7 /Range [0 1]", "ab"))).isNull();
    }

    @Test
    void refusesFunctionsThatAreNotSupportedOrMalformed() throws Exception {
        assertThat(function(stream("/FunctionType 4 /Domain [0 1] /Range [0 1]", "{ dup mul }"))).isNull();
        assertThat(function(stream(
                "/FunctionType 0 /Domain [0 1 0 1] /Size [2 2] /BitsPerSample 8 /Range [0 1]", "abcd"))).isNull();
        assertThat(function("<< /FunctionType 2 /Domain [0 1] /C0 [0 0] /C1 [1] /N 1 >>")).isNull();
        assertThat(function("<< /FunctionType 3 /Domain [0 1] /Functions [] /Bounds [] /Encode [] >>")).isNull();
        assertThat(function("42")).isNull();
        assertThat(PdfFunction.of(null)).isNull();
    }

    @Test
    void refusesStitchingFunctionThatContainsItself() throws Exception {
        // object 2 is a stitching function whose only part is object 2
        List<String> objects = new ArrayList<>();
        objects.add("<< /Type /Catalog /Pages 3 0 R /F 2 0 R >>");
        objects.add("<< /FunctionType 3 /Domain [0 1] /Functions [2 0 R] /Bounds [] /Encode [0 1] >>");
        objects.add("<< /Type /Pages /Kids [] /Count 0 >>");

        try (PdfReader reader = new PdfReader(pdf(objects))) {
            assertThat(PdfFunction.of(reader.getCatalog().get(FUNCTION))).isNull();
        }
    }

    /**
     * Reads a function from a PDF file that has it as its second object.
     */
    private static PdfFunction function(String object) throws Exception {
        List<String> objects = new ArrayList<>();
        objects.add("<< /Type /Catalog /Pages 3 0 R /F 2 0 R >>");
        objects.add(object);
        objects.add("<< /Type /Pages /Kids [] /Count 0 >>");
        try (PdfReader reader = new PdfReader(pdf(objects))) {
            PdfObject function = reader.getCatalog().get(FUNCTION);
            return PdfFunction.of(function);
        }
    }

    private static String stream(String entries, String content) {
        return "<< " + entries + " /Length " + content.length() + " >>\nstream\n" + content + "\nendstream";
    }

    private static byte[] pdf(List<String> objects) {
        StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<>();
        for (int k = 0; k < objects.size(); k++) {
            offsets.add(pdf.length());
            pdf.append(k + 1).append(" 0 obj\n").append(objects.get(k)).append("\nendobj\n");
        }
        int xref = pdf.length();
        pdf.append("xref\n0 ").append(objects.size() + 1).append("\n0000000000 65535 f \n");
        for (int offset : offsets) {
            pdf.append(String.format("%010d 00000 n ", offset)).append('\n');
        }
        pdf.append("trailer\n<< /Size ").append(objects.size() + 1).append(" /Root 1 0 R >>\nstartxref\n")
                .append(xref).append("\n%%EOF\n");
        return pdf.toString().getBytes(StandardCharsets.ISO_8859_1);
    }
}
