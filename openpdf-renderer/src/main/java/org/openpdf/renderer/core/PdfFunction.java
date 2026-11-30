/*
 * Copyright 2026 the OpenPDF contributors.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 */
package org.openpdf.renderer.core;

import java.io.IOException;

import org.openpdf.text.pdf.PRIndirectReference;
import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfNumber;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;

/**
 * A PDF function (PDF 32000-1, section 7.10) with one input value, which is what shadings and the tint
 * transforms of Separation color spaces use.
 *
 * <p>Sampled functions (type 0), exponential interpolation functions (type 2) and stitching functions (type 3)
 * are supported. PostScript calculator functions (type 4) and functions with more than one input are not:
 * {@link #of(PdfObject)} returns {@code null} for them and the caller draws nothing or falls back.</p>
 *
 * <p>The function comes from the file, so every size in it is checked against the data that is there, and
 * stitching functions are only followed a few levels deep.</p>
 */
abstract class PdfFunction {

    /**
     * How deep stitching functions can be nested.
     */
    private static final int MAX_DEPTH = 8;

    /**
     * The largest number of functions in a stitching function or in an array of functions.
     */
    private static final int MAX_FUNCTIONS = 256;

    /**
     * The largest number of output values of a function.
     */
    private static final int MAX_OUTPUTS = 32;

    /**
     * The largest number of functions that are read for one function, counting the parts of stitching
     * functions. Parts can be shared, so that a few objects describe very many functions.
     */
    private static final int MAX_FUNCTIONS_READ = 1024;

    private static final PdfName SIZE = new PdfName("Size");
    private static final PdfName FUNCTIONS = new PdfName("Functions");

    private final float domainMin;
    private final float domainMax;
    private final float[] range;

    private PdfFunction(PdfDictionary dictionary) {
        float[] domain = floats(dictionary.getAsArray(PdfName.DOMAIN));
        if (domain != null && domain.length >= 2 && domain[0] <= domain[1]) {
            domainMin = domain[0];
            domainMax = domain[1];
        } else {
            domainMin = 0f;
            domainMax = 1f;
        }
        range = floats(dictionary.getAsArray(PdfName.RANGE));
    }

    private PdfFunction() {
        domainMin = Float.NEGATIVE_INFINITY;
        domainMax = Float.POSITIVE_INFINITY;
        range = null;
    }

    /**
     * Reads a function, or an array of functions that each give one output value.
     *
     * @param object the function dictionary, function stream or array of functions, possibly as a reference
     * @return the function, or {@code null} if it is missing, malformed or of a kind that is not supported
     */
    static PdfFunction of(PdfObject object) {
        try {
            return read(object, 0, new int[]{MAX_FUNCTIONS_READ});
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static PdfFunction read(PdfObject object, int depth, int[] budget) throws IOException {
        PdfObject direct = object instanceof PRIndirectReference reference
                ? PdfReader.getPdfObject(reference) : object;
        if (depth > MAX_DEPTH || direct == null || --budget[0] < 0) {
            return null;
        }
        if (direct instanceof PdfArray array) {
            return Combined.read(array, depth, budget);
        }
        if (!(direct instanceof PdfDictionary dictionary)) {
            return null;
        }
        PdfNumber type = dictionary.getAsNumber(PdfName.FUNCTIONTYPE);
        if (type == null) {
            return null;
        }
        switch (type.intValue()) {
            case 0 -> {
                return direct instanceof PRStream stream ? Sampled.read(stream) : null;
            }
            case 2 -> {
                return new Exponential(dictionary);
            }
            case 3 -> {
                return Stitching.read(dictionary, depth, budget);
            }
            default -> {
                return null;
            }
        }
    }

    /**
     * The number of values that {@link #evaluate(float)} returns.
     */
    abstract int outputs();

    /**
     * Calculates the function for a value that lies in its domain.
     */
    abstract float[] calculate(float x);

    /**
     * Evaluates the function.
     *
     * @param x the input value, which is clipped to the domain of the function
     * @return the output values, clipped to the range of the function if it has one
     */
    final float[] evaluate(float x) {
        float[] out = calculate(clip(x, domainMin, domainMax));
        if (range != null) {
            for (int k = 0; k < out.length && 2 * k + 1 < range.length; k++) {
                out[k] = clip(out[k], range[2 * k], range[2 * k + 1]);
            }
        }
        return out;
    }

    private static float clip(float value, float min, float max) {
        if (Float.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static float interpolate(float x, float xMin, float xMax, float yMin, float yMax) {
        if (xMax == xMin) {
            return yMin;
        }
        return yMin + (x - xMin) * (yMax - yMin) / (xMax - xMin);
    }

    private static float[] floats(PdfArray array) {
        if (array == null) {
            return null;
        }
        float[] values = new float[array.size()];
        for (int k = 0; k < values.length; k++) {
            PdfNumber number = array.getAsNumber(k);
            if (number == null) {
                return null;
            }
            values[k] = number.floatValue();
        }
        return values;
    }

    /**
     * Type 2: interpolates between two sets of values with an exponent.
     */
    private static final class Exponential extends PdfFunction {

        private final float[] c0;
        private final float[] c1;
        private final float exponent;

        Exponential(PdfDictionary dictionary) {
            super(dictionary);
            float[] first = floats(dictionary.getAsArray(PdfName.C0));
            float[] second = floats(dictionary.getAsArray(PdfName.C1));
            c0 = first == null || first.length == 0 ? new float[]{0f} : first;
            c1 = second == null || second.length == 0 ? new float[]{1f} : second;
            if (c0.length != c1.length || c0.length > MAX_OUTPUTS) {
                throw new IllegalArgumentException("C0 and C1 do not match");
            }
            PdfNumber n = dictionary.getAsNumber(PdfName.N);
            exponent = n == null ? 1f : n.floatValue();
        }

        @Override
        int outputs() {
            return c0.length;
        }

        @Override
        float[] calculate(float x) {
            double power = exponent == 1f ? x : Math.pow(x, exponent);
            if (Double.isNaN(power) || Double.isInfinite(power)) {
                power = 0;
            }
            float[] out = new float[c0.length];
            for (int k = 0; k < out.length; k++) {
                out[k] = (float) (c0[k] + power * (c1[k] - c0[k]));
            }
            return out;
        }
    }

    /**
     * Type 3: divides the domain into parts that each have their own function.
     */
    private static final class Stitching extends PdfFunction {

        private final PdfFunction[] functions;
        private final float[] bounds;
        private final float[] encode;
        private final float min;
        private final float max;

        private Stitching(PdfDictionary dictionary, PdfFunction[] functions, float[] bounds, float[] encode) {
            super(dictionary);
            this.functions = functions;
            this.bounds = bounds;
            this.encode = encode;
            float[] domain = floats(dictionary.getAsArray(PdfName.DOMAIN));
            this.min = domain != null && domain.length >= 2 ? domain[0] : 0f;
            this.max = domain != null && domain.length >= 2 ? domain[1] : 1f;
        }

        static PdfFunction read(PdfDictionary dictionary, int depth, int[] budget) throws IOException {
            PdfArray parts = dictionary.getAsArray(FUNCTIONS);
            float[] bounds = floats(dictionary.getAsArray(PdfName.BOUNDS));
            float[] encode = floats(dictionary.getAsArray(PdfName.ENCODE));
            if (parts == null || parts.isEmpty() || parts.size() > MAX_FUNCTIONS || bounds == null
                    || bounds.length != parts.size() - 1 || encode == null || encode.length < 2 * parts.size()) {
                return null;
            }
            PdfFunction[] functions = new PdfFunction[parts.size()];
            for (int k = 0; k < functions.length; k++) {
                functions[k] = PdfFunction.read(parts.getPdfObject(k), depth + 1, budget);
                if (functions[k] == null || functions[k].outputs() != functions[0].outputs()) {
                    return null;
                }
            }
            return new Stitching(dictionary, functions, bounds, encode);
        }

        @Override
        int outputs() {
            return functions[0].outputs();
        }

        @Override
        float[] calculate(float x) {
            int part = 0;
            while (part < bounds.length && x >= bounds[part]) {
                part++;
            }
            float low = part == 0 ? min : bounds[part - 1];
            float high = part == bounds.length ? max : bounds[part];
            float encoded = interpolate(x, low, high, encode[2 * part], encode[2 * part + 1]);
            return functions[part].evaluate(encoded);
        }
    }

    /**
     * Type 0: a table of samples, with linear interpolation between them.
     */
    private static final class Sampled extends PdfFunction {

        private final byte[] data;
        private final int size;
        private final int bits;
        private final int outputs;
        private final float[] encode;
        private final float[] decode;
        private final float min;
        private final float max;

        private Sampled(PRStream stream, byte[] data, int size, int bits, float[] range) {
            super(stream);
            this.data = data;
            this.size = size;
            this.bits = bits;
            this.outputs = range.length / 2;
            float[] domain = floats(stream.getAsArray(PdfName.DOMAIN));
            this.min = domain != null && domain.length >= 2 ? domain[0] : 0f;
            this.max = domain != null && domain.length >= 2 ? domain[1] : 1f;
            float[] givenEncode = floats(stream.getAsArray(PdfName.ENCODE));
            this.encode = givenEncode != null && givenEncode.length >= 2 ? givenEncode : new float[]{0f, size - 1f};
            float[] givenDecode = floats(stream.getAsArray(PdfName.DECODE));
            this.decode = givenDecode != null && givenDecode.length >= range.length ? givenDecode : range;
        }

        static PdfFunction read(PRStream stream) throws IOException {
            float[] sizes = floats(stream.getAsArray(SIZE));
            float[] range = floats(stream.getAsArray(PdfName.RANGE));
            PdfNumber bitsPerSample = stream.getAsNumber(PdfName.BITSPERSAMPLE);
            if (sizes == null || sizes.length != 1 || range == null || range.length < 2
                    || range.length > 2 * MAX_OUTPUTS || bitsPerSample == null) {
                // more than one input, or required entries are missing
                return null;
            }
            int size = (int) sizes[0];
            int bits = bitsPerSample.intValue();
            if (size < 1 || !isSampleSize(bits)) {
                return null;
            }
            byte[] data = PdfReader.getStreamBytes(stream);
            // the table must be in the data: the file states its size, the data shows what is there
            long neededBits = (long) size * (range.length / 2) * bits;
            if (neededBits > 8L * data.length) {
                return null;
            }
            return new Sampled(stream, data, size, bits, range);
        }

        private static boolean isSampleSize(int bits) {
            return bits == 1 || bits == 2 || bits == 4 || bits == 8 || bits == 12 || bits == 16 || bits == 24
                    || bits == 32;
        }

        @Override
        int outputs() {
            return outputs;
        }

        @Override
        float[] calculate(float x) {
            float position = clip(interpolate(x, min, max, encode[0], encode[1]), 0f, size - 1f);
            int first = (int) Math.floor(position);
            int second = Math.min(first + 1, size - 1);
            float fraction = position - first;
            double largest = Math.pow(2, bits) - 1;
            float[] out = new float[outputs];
            for (int k = 0; k < outputs; k++) {
                double sample = sample(first, k) + fraction * (double) (sample(second, k) - sample(first, k));
                out[k] = (float) (decode[2 * k] + sample / largest * (decode[2 * k + 1] - decode[2 * k]));
            }
            return out;
        }

        /**
         * Reads one sample, which is stored with the most significant bit first.
         */
        private long sample(int index, int output) {
            long bit = ((long) index * outputs + output) * bits;
            long value = 0;
            for (int k = 0; k < bits; k++, bit++) {
                int current = (data[(int) (bit >> 3)] >> (7 - (int) (bit & 7))) & 1;
                value = (value << 1) | current;
            }
            return value;
        }
    }

    /**
     * An array of functions that each give one of the output values.
     */
    private static final class Combined extends PdfFunction {

        private final PdfFunction[] functions;

        private Combined(PdfFunction[] functions) {
            this.functions = functions;
        }

        static PdfFunction read(PdfArray array, int depth, int[] budget) throws IOException {
            if (array.isEmpty() || array.size() > MAX_OUTPUTS) {
                return null;
            }
            PdfFunction[] functions = new PdfFunction[array.size()];
            for (int k = 0; k < functions.length; k++) {
                PdfObject element = array.getPdfObject(k);
                PdfObject direct = element instanceof PRIndirectReference reference
                        ? PdfReader.getPdfObject(reference) : element;
                if (direct instanceof PdfArray) {
                    return null;
                }
                functions[k] = PdfFunction.read(direct, depth + 1, budget);
                if (functions[k] == null || functions[k].outputs() != 1) {
                    return null;
                }
            }
            return functions.length == 1 ? functions[0] : new Combined(functions);
        }

        @Override
        int outputs() {
            return functions.length;
        }

        @Override
        float[] calculate(float x) {
            float[] out = new float[functions.length];
            for (int k = 0; k < out.length; k++) {
                out[k] = functions[k].evaluate(x)[0];
            }
            return out;
        }
    }
}
