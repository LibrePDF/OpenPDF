package org.openpdf.text.pdf;

import java.awt.color.ICC_Profile;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Creates a small CMYK ICC profile (ICC v2 output profile with Lab lookup tables) for tests, so that the tests need no
 * profile file with license restrictions. The profile models a simple printing condition: CMYK is converted to sRGB
 * with {@code R = (1 - C)(1 - K)} and back with full gray component replacement. It is not meant for real printing.
 */
final class TestCmykProfile {

    private static final int A2B_GRID = 5;
    private static final int B2A_GRID = 17;
    private static final double[] D50 = {0.9642, 1.0, 0.8249};

    private TestCmykProfile() {
    }

    static ICC_Profile create() {
        return ICC_Profile.getInstance(createBytes());
    }

    static byte[] createBytes() {
        List<Tag> tags = new ArrayList<>();
        tags.add(new Tag("desc", textDescription("OpenPDF test CMYK")));
        tags.add(new Tag("cprt", text("No copyright, use freely")));
        tags.add(new Tag("wtpt", xyz(D50)));
        tags.add(new Tag("A2B0", cmykToLab()));
        tags.add(new Tag("B2A0", labToCmyk()));

        int offset = 128 + 4 + tags.size() * 12;
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int[] offsets = new int[tags.size()];
        for (int i = 0; i < tags.size(); i++) {
            offsets[i] = offset + data.size();
            byte[] tagData = tags.get(i).data();
            data.writeBytes(tagData);
            while (data.size() % 4 != 0) {
                data.write(0);
            }
        }
        int size = offset + data.size();

        ByteBuffer profile = ByteBuffer.allocate(size);
        profile.putInt(size);
        profile.putInt(0);
        profile.putInt(0x02100000);
        profile.put(ascii("prtr"));
        profile.put(ascii("CMYK"));
        profile.put(ascii("Lab "));
        profile.putShort((short) 2026).putShort((short) 1).putShort((short) 1);
        profile.putShort((short) 0).putShort((short) 0).putShort((short) 0);
        profile.put(ascii("acsp"));
        profile.position(64);
        profile.putInt(0);
        profile.putInt(s15Fixed16(D50[0])).putInt(s15Fixed16(D50[1])).putInt(s15Fixed16(D50[2]));
        profile.position(128);
        profile.putInt(tags.size());
        for (int i = 0; i < tags.size(); i++) {
            profile.put(ascii(tags.get(i).signature()));
            profile.putInt(offsets[i]);
            profile.putInt(tags.get(i).data().length);
        }
        profile.put(data.toByteArray());
        return profile.array();
    }

    private static byte[] cmykToLab() {
        int nodes = (int) Math.pow(A2B_GRID, 4);
        short[] clut = new short[nodes * 3];
        int n = 0;
        for (int c = 0; c < A2B_GRID; c++) {
            for (int m = 0; m < A2B_GRID; m++) {
                for (int y = 0; y < A2B_GRID; y++) {
                    for (int k = 0; k < A2B_GRID; k++) {
                        double kk = k / (A2B_GRID - 1.0);
                        double r = (1 - c / (A2B_GRID - 1.0)) * (1 - kk);
                        double g = (1 - m / (A2B_GRID - 1.0)) * (1 - kk);
                        double b = (1 - y / (A2B_GRID - 1.0)) * (1 - kk);
                        double[] lab = srgbToLab(r, g, b);
                        clut[n++] = (short) Math.round(lab[0] * 652.8);
                        clut[n++] = (short) Math.round((lab[1] + 128) * 256);
                        clut[n++] = (short) Math.round((lab[2] + 128) * 256);
                    }
                }
            }
        }
        return lut16(4, 3, A2B_GRID, clut);
    }

    private static byte[] labToCmyk() {
        int nodes = B2A_GRID * B2A_GRID * B2A_GRID;
        short[] clut = new short[nodes * 4];
        int n = 0;
        for (int li = 0; li < B2A_GRID; li++) {
            for (int ai = 0; ai < B2A_GRID; ai++) {
                for (int bi = 0; bi < B2A_GRID; bi++) {
                    double l = li * 100.0 / (B2A_GRID - 1);
                    double a = ai * 255.0 / (B2A_GRID - 1) - 128;
                    double b = bi * 255.0 / (B2A_GRID - 1) - 128;
                    double[] rgb = labToSrgb(l, a, b);
                    double k = 1 - Math.max(rgb[0], Math.max(rgb[1], rgb[2]));
                    double scale = k >= 1 ? 0 : 1 / (1 - k);
                    clut[n++] = ushort((1 - rgb[0] - k) * scale);
                    clut[n++] = ushort((1 - rgb[1] - k) * scale);
                    clut[n++] = ushort((1 - rgb[2] - k) * scale);
                    clut[n++] = ushort(k);
                }
            }
        }
        return lut16(3, 4, B2A_GRID, clut);
    }

    private static byte[] lut16(int inputs, int outputs, int grid, short[] clut) {
        ByteBuffer lut = ByteBuffer.allocate(52 + inputs * 4 + clut.length * 2 + outputs * 4);
        lut.put(ascii("mft2"));
        lut.putInt(0);
        lut.put((byte) inputs).put((byte) outputs).put((byte) grid).put((byte) 0);
        int[] identity = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        for (int value : identity) {
            lut.putInt(value << 16);
        }
        lut.putShort((short) 2).putShort((short) 2);
        for (int i = 0; i < inputs; i++) {
            lut.putShort((short) 0).putShort((short) 0xFFFF);
        }
        for (short value : clut) {
            lut.putShort(value);
        }
        for (int i = 0; i < outputs; i++) {
            lut.putShort((short) 0).putShort((short) 0xFFFF);
        }
        return lut.array();
    }

    private static double[] srgbToLab(double r, double g, double b) {
        double lr = linear(r);
        double lg = linear(g);
        double lb = linear(b);
        double x = 0.4360747 * lr + 0.3850649 * lg + 0.1430804 * lb;
        double y = 0.2225045 * lr + 0.7168786 * lg + 0.0606169 * lb;
        double z = 0.0139322 * lr + 0.0971045 * lg + 0.7141733 * lb;
        double fx = labF(x / D50[0]);
        double fy = labF(y / D50[1]);
        double fz = labF(z / D50[2]);
        return new double[]{clamp(116 * fy - 16, 0, 100), clamp(500 * (fx - fy), -128, 127.99),
                clamp(200 * (fy - fz), -128, 127.99)};
    }

    private static double[] labToSrgb(double l, double a, double b) {
        double fy = (l + 16) / 116;
        double fx = fy + a / 500;
        double fz = fy - b / 200;
        double x = labFInverse(fx) * D50[0];
        double y = labFInverse(fy) * D50[1];
        double z = labFInverse(fz) * D50[2];
        double lr = 3.1338561 * x - 1.6168667 * y - 0.4906146 * z;
        double lg = -0.9787684 * x + 1.9161415 * y + 0.0334540 * z;
        double lb = 0.0719453 * x - 0.2289914 * y + 1.4052427 * z;
        return new double[]{gamma(lr), gamma(lg), gamma(lb)};
    }

    private static double linear(double v) {
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static double gamma(double v) {
        double c = clamp(v, 0, 1);
        return c <= 0.0031308 ? c * 12.92 : 1.055 * Math.pow(c, 1 / 2.4) - 0.055;
    }

    private static double labF(double t) {
        return t > 216.0 / 24389 ? Math.cbrt(t) : (24389.0 / 27 * t + 16) / 116;
    }

    private static double labFInverse(double f) {
        double cube = f * f * f;
        return cube > 216.0 / 24389 ? cube : (116 * f - 16) * 27 / 24389;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private static short ushort(double v) {
        return (short) Math.round(clamp(v, 0, 1) * 65535);
    }

    private static int s15Fixed16(double v) {
        return (int) Math.round(v * 65536);
    }

    private static byte[] xyz(double[] xyz) {
        ByteBuffer tag = ByteBuffer.allocate(20);
        tag.put(ascii("XYZ ")).putInt(0);
        for (double v : xyz) {
            tag.putInt(s15Fixed16(v));
        }
        return tag.array();
    }

    private static byte[] text(String text) {
        byte[] ascii = (text + "\0").getBytes(StandardCharsets.US_ASCII);
        ByteBuffer tag = ByteBuffer.allocate(8 + ascii.length);
        tag.put(ascii("text")).putInt(0).put(ascii);
        return tag.array();
    }

    private static byte[] textDescription(String text) {
        byte[] ascii = (text + "\0").getBytes(StandardCharsets.US_ASCII);
        ByteBuffer tag = ByteBuffer.allocate(12 + ascii.length + 8 + 3 + 67);
        tag.put(ascii("desc")).putInt(0).putInt(ascii.length).put(ascii);
        tag.putInt(0).putInt(0);
        tag.putShort((short) 0).put((byte) 0);
        return tag.array();
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    private record Tag(String signature, byte[] data) {
    }
}
