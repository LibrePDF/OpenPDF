package org.openpdf.render;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Rectangle;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.pdf.ITextRenderer;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.w3c.dom.Element;

/**
 * Layout of flex containers: the positions and sizes of the boxes, in CSS pixels.
 */
class FlexLayoutTest {

    private static final String PAGE = "@page { size: 800px 1000px; margin: 0 } body { margin: 0 } "
            + "#c { width: 600px } .i { height: 50px } ";

    private ITextRenderer renderer;

    private void layout(String css, String body) {
        renderer = new ITextRenderer();
        renderer.setDocumentFromString("<html><head><style>" + PAGE + css + "</style></head><body>"
                + body + "</body></html>");
        renderer.layout();
    }

    /**
     * The margin box of the first box of an element.
     */
    private Rectangle box(String id) {
        Element element = renderer.getDocument().getElementById(id);
        if (element == null) {
            element = findById(renderer.getDocument().getDocumentElement(), id);
        }
        List<Box> boxes = renderer.getRootBox().getElementBoxes(element);
        assertThat(boxes).as("boxes of #" + id).isNotEmpty();
        Box box = boxes.getFirst();
        int dots = renderer.getSharedContext().getDotsPerPixel();
        return new Rectangle(Math.round((float) box.getAbsX() / dots), Math.round((float) box.getAbsY() / dots),
                Math.round((float) box.getWidth() / dots), Math.round((float) box.getHeight() / dots));
    }

    private static Element findById(Element element, String id) {
        if (id.equals(element.getAttribute("id"))) {
            return element;
        }
        for (var node = element.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element child) {
                Element found = findById(child, id);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static String items(String... styles) {
        StringBuilder html = new StringBuilder("<div id='c'>");
        for (int i = 0; i < styles.length; i++) {
            html.append("<div id='i").append(i + 1).append("' class='i' style='").append(styles[i])
                    .append("'></div>");
        }
        return html.append("</div>").toString();
    }

    @Test
    void itemsOfARowAreNextToEachOther() {
        layout("#c { display: flex }", items("width: 100px", "width: 150px", "width: 50px"));

        assertThat(box("i1")).isEqualTo(new Rectangle(0, 0, 100, 50));
        assertThat(box("i2")).isEqualTo(new Rectangle(100, 0, 150, 50));
        assertThat(box("i3")).isEqualTo(new Rectangle(250, 0, 50, 50));
        assertThat(box("c")).isEqualTo(new Rectangle(0, 0, 600, 50));
    }

    @Test
    void inlineChildrenAndTextBecomeItems() {
        layout("#c { display: flex; gap: 10px }",
                "<div id='c'><span id='a'>one</span> two <b id='b'>three</b></div><div id='after'>after</div>");

        Rectangle first = box("a");
        Rectangle last = box("b");
        assertThat(first.x).isZero();
        assertThat(first.width).isGreaterThan(10);
        // the text between the two elements is an item of its own, with a gap on both sides
        assertThat(last.x).isGreaterThan(first.x + first.width + 20 + 10);
        assertThat(last.y).isEqualTo(first.y);
        assertThat(box("after").y).isEqualTo(box("c").height);
    }

    @Test
    void flexGrowSharesTheFreeSpace() {
        layout("#c { display: flex }", items("flex: 1", "flex: 2", "width: 90px"));

        assertThat(box("i1")).isEqualTo(new Rectangle(0, 0, 170, 50));
        assertThat(box("i2")).isEqualTo(new Rectangle(170, 0, 340, 50));
        assertThat(box("i3")).isEqualTo(new Rectangle(510, 0, 90, 50));
    }

    @Test
    void flexGrowStopsAtMaxWidth() {
        layout("#c { display: flex }", items("flex: 1; max-width: 100px", "flex: 1"));

        assertThat(box("i1").width).isEqualTo(100);
        assertThat(box("i2")).isEqualTo(new Rectangle(100, 0, 500, 50));
    }

    @Test
    void itemsShrinkInProportionToTheirBasis() {
        layout("#c { display: flex }", items("width: 600px", "width: 300px", "width: 300px; flex-shrink: 0"));

        // 600px too many: the first item gives up twice as much as the second, the third nothing
        assertThat(box("i1").width).isEqualTo(200);
        assertThat(box("i2").width).isEqualTo(100);
        assertThat(box("i3")).isEqualTo(new Rectangle(300, 0, 300, 50));
    }

    @Test
    void itemsDoNotShrinkBelowTheirContentOrMinWidth() {
        layout("#c { display: flex }", "<div id='c'>"
                + "<div id='i1' style='width: 500px'><div style='width: 250px; height: 10px'></div></div>"
                + "<div id='i2' style='width: 500px; min-width: 300px'></div></div>");

        assertThat(box("i1").width).isEqualTo(300);
        assertThat(box("i2").width).isEqualTo(300);
    }

    @Test
    void flexBasisReplacesTheWidthAndPaddingIsKept() {
        layout("#c { display: flex }",
                items("flex: 0 0 200px; width: 50px", "flex-basis: 25%; padding: 0 10px",
                        "flex: 1 1 0; box-sizing: border-box; padding-left: 20px"));

        assertThat(box("i1").width).isEqualTo(200);
        assertThat(box("i2")).isEqualTo(new Rectangle(200, 0, 170, 50));
        assertThat(box("i3")).isEqualTo(new Rectangle(370, 0, 230, 50));
    }

    @Test
    void justifyContentDistributesTheFreeSpace() {
        String items = items("width: 100px", "width: 100px", "width: 100px");

        layout("#c { display: flex; justify-content: flex-end }", items);
        assertThat(box("i1").x).isEqualTo(300);
        assertThat(box("i3").x).isEqualTo(500);

        layout("#c { display: flex; justify-content: center }", items);
        assertThat(box("i1").x).isEqualTo(150);
        assertThat(box("i3").x).isEqualTo(350);

        layout("#c { display: flex; justify-content: space-between }", items);
        assertThat(List.of(box("i1").x, box("i2").x, box("i3").x)).containsExactly(0, 250, 500);

        layout("#c { display: flex; justify-content: space-around }", items);
        assertThat(List.of(box("i1").x, box("i2").x, box("i3").x)).containsExactly(50, 250, 450);

        layout("#c { display: flex; justify-content: space-evenly }", items);
        assertThat(List.of(box("i1").x, box("i2").x, box("i3").x)).containsExactly(75, 250, 425);
    }

    @Test
    void gapSeparatesTheItems() {
        layout("#c { display: flex; gap: 20px }", items("flex: 1", "flex: 1", "flex: 1"));

        assertThat(box("i1")).isEqualTo(new Rectangle(0, 0, 187, 50));
        assertThat(box("i2").x).isEqualTo(207);
        assertThat(box("i3").x + box("i3").width).isEqualTo(600);
    }

    @Test
    void autoMarginTakesTheFreeSpace() {
        layout("#c { display: flex; justify-content: center }",
                items("width: 100px", "width: 100px; margin-left: auto"));

        assertThat(box("i1").x).isZero();
        assertThat(box("i2").x).isEqualTo(500);
    }

    @Test
    void itemsStretchToTheHeightOfTheLine() {
        layout("#c { display: flex } .i { height: auto }",
                "<div id='c'><div id='i1' style='width: 100px; height: 80px'></div>"
                        + "<div id='i2' style='width: 100px'></div>"
                        + "<div id='i3' style='width: 100px; align-self: flex-start'>x</div></div>");

        assertThat(box("i2")).isEqualTo(new Rectangle(100, 0, 100, 80));
        assertThat(box("i3").height).isLessThan(40);
        assertThat(box("c").height).isEqualTo(80);
    }

    @Test
    void alignItemsPlacesTheItemsOnTheCrossAxis() {
        String items = items("width: 100px; height: 100px", "width: 100px; height: 40px",
                "width: 100px; height: 20px; align-self: flex-start");

        layout("#c { display: flex; align-items: center }", items);
        assertThat(box("i2").y).isEqualTo(30);
        assertThat(box("i3").y).isZero();

        layout("#c { display: flex; align-items: flex-end }", items);
        assertThat(box("i2").y).isEqualTo(60);

        layout("#c { display: flex; align-items: center; height: 200px }", items);
        assertThat(box("i1").y).isEqualTo(50);
        assertThat(box("i2").y).isEqualTo(80);
        assertThat(box("c").height).isEqualTo(200);
    }

    @Test
    void rowReverseAndOrderChangeTheOrder() {
        layout("#c { display: flex; flex-direction: row-reverse }", items("width: 100px", "width: 200px"));
        assertThat(box("i1").x).isEqualTo(500);
        assertThat(box("i2").x).isEqualTo(300);

        layout("#c { display: flex }", items("width: 100px; order: 2", "width: 200px", "width: 50px; order: -1"));
        assertThat(box("i3").x).isZero();
        assertThat(box("i2").x).isEqualTo(50);
        assertThat(box("i1").x).isEqualTo(250);
    }

    @Test
    void itemsWrapToTheNextLine() {
        layout("#c { display: flex; flex-flow: row wrap; gap: 10px 20px }",
                items("width: 250px", "width: 250px; height: 70px", "width: 250px", "flex: 1"));

        assertThat(box("i1")).isEqualTo(new Rectangle(0, 0, 250, 50));
        assertThat(box("i2")).isEqualTo(new Rectangle(270, 0, 250, 70));
        assertThat(box("i3")).isEqualTo(new Rectangle(0, 80, 250, 50));
        assertThat(box("i4")).isEqualTo(new Rectangle(270, 80, 330, 50));
        assertThat(box("c").height).isEqualTo(130);
    }

    @Test
    void itemsOfAColumnAreBelowEachOther() {
        layout("#c { display: flex; flex-direction: column; gap: 10px }",
                items("", "width: 100px", "margin-left: auto; width: 100px"));

        assertThat(box("i1")).isEqualTo(new Rectangle(0, 0, 600, 50));
        assertThat(box("i2")).isEqualTo(new Rectangle(0, 60, 100, 50));
        assertThat(box("i3")).isEqualTo(new Rectangle(500, 120, 100, 50));
        assertThat(box("c").height).isEqualTo(170);
    }

    @Test
    void itemsOfAColumnThatAreNotStretchedAreAsWideAsTheirContent() {
        layout("#c { display: flex; flex-direction: column; align-items: center }",
                "<div id='c'><div id='i1'><div style='width: 200px; height: 10px'></div></div>"
                        + "<div id='i2' style='align-self: flex-end; width: 100px; height: 10px'></div></div>");

        assertThat(box("i1")).isEqualTo(new Rectangle(200, 0, 200, 10));
        assertThat(box("i2")).isEqualTo(new Rectangle(500, 10, 100, 10));
    }

    @Test
    void aColumnWithAHeightDistributesItsFreeSpace() {
        layout("#c { display: flex; flex-direction: column; height: 400px }",
                items("", "flex: 1", "height: 100px"));
        assertThat(box("i2")).isEqualTo(new Rectangle(0, 50, 600, 250));
        assertThat(box("i3").y).isEqualTo(300);
        assertThat(box("c").height).isEqualTo(400);

        layout("#c { display: flex; flex-direction: column; min-height: 400px; justify-content: space-between }",
                items("", ""));
        assertThat(box("i2").y).isEqualTo(350);

        layout("#c { display: flex; flex-direction: column-reverse; height: 400px }", items("", ""));
        assertThat(box("i1").y).isEqualTo(350);
        assertThat(box("i2").y).isEqualTo(300);
    }

    @Test
    void aNestedColumnIsStretchedAndPushesItsLastItemDown() {
        layout("#c { display: flex } #card { display: flex; flex-direction: column; width: 200px }",
                "<div id='c'><div style='width: 100px; height: 300px'></div>"
                        + "<div id='card'><div id='title' style='height: 40px'></div>"
                        + "<div id='footer' style='height: 30px; margin-top: auto'></div></div></div>");

        assertThat(box("card")).isEqualTo(new Rectangle(100, 0, 200, 300));
        assertThat(box("footer")).isEqualTo(new Rectangle(100, 270, 200, 30));
    }

    @Test
    void inlineFlexIsAsWideAsItsItems() {
        layout("#f { display: inline-flex; gap: 10px }",
                "<div>before <span id='f'><span id='a' style='width: 40px'>a</span>"
                        + "<span id='b' style='width: 60px'>b</span></span> after</div>");

        assertThat(box("f").width).isEqualTo(110);
        assertThat(box("b").x - box("a").x).isEqualTo(50);
        assertThat(box("a").y).isEqualTo(box("b").y);
    }

    @Test
    void marginsOfItemsDoNotCollapse() {
        layout("#c { display: flex; flex-direction: column } .i { margin: 10px 0 }", items("", ""));

        // the margin box of every item is 70px high, and the margins stay inside the container
        assertThat(box("i1")).isEqualTo(new Rectangle(0, 0, 600, 70));
        assertThat(box("i2").y).isEqualTo(70);
        assertThat(box("c")).isEqualTo(new Rectangle(0, 0, 600, 140));
    }

    @Test
    void floatAndInlineBlockOfAnItemAreIgnored() {
        layout("#c { display: flex }",
                items("float: right; width: 100px", "display: inline-block; width: 100px"));

        assertThat(box("i1")).isEqualTo(new Rectangle(0, 0, 100, 50));
        assertThat(box("i2")).isEqualTo(new Rectangle(100, 0, 100, 50));
    }

    @Test
    void anAbsoluteChildIsNotAnItem() {
        layout("#c { display: flex; gap: 10px; position: relative }",
                "<div id='c'><div id='i1' class='i' style='width: 100px'></div>"
                        + "<div id='abs' style='position: absolute; top: 5px; left: 7px; width: 20px'>x</div>"
                        + "<div id='i2' class='i' style='width: 100px'></div></div>");

        // one gap between the two items: the absolute box does not take part
        assertThat(box("i2").x).isEqualTo(110);
        assertThat(box("c").height).isEqualTo(50);
    }

    @Test
    void anItemOfAColumnStartsANewPageWhenAsked() {
        layout("#c { display: flex; flex-direction: column }",
                items("height: 300px", "height: 300px; page-break-before: always",
                        "height: 800px; page-break-inside: avoid"));

        assertThat(box("i2").y).isEqualTo(1000);
        // the third item does not fit on the second page any more
        assertThat(box("i3").y).isEqualTo(2000);
        assertThat(renderer.getRootBox().getLayer().getPages()).hasSize(3);
    }

    @Test
    void theTextOfARowIsWrittenToThePdf() throws Exception {
        renderer = new ITextRenderer();
        renderer.setDocumentFromString("<html><body><div style='display: flex; gap: 12px'>"
                + "<div style='flex: 1'>Left column with some words that wrap</div>"
                + "<div style='flex: 1'>Right column</div></div><p>After</p></body></html>");
        renderer.layout();
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        renderer.createPDF(pdf);

        PdfReader reader = new PdfReader(pdf.toByteArray());
        String text = new PdfTextExtractor(reader).getTextFromPage(1);
        reader.close();
        assertThat(text).contains("Left column").contains("Right column").contains("After");
    }

    @Test
    void aContainerWithoutItemsHasNoHeight() {
        layout("#c { display: flex }", "<div id='c'>   </div><div id='after'>after</div>");

        assertThat(box("c").height).isZero();
        assertThat(box("after").y).isZero();
    }

    @Test
    void deeplyNestedContainersAreLaidOutInReasonableTime() {
        StringBuilder html = new StringBuilder();
        int depth = 40;
        for (int i = 0; i < depth; i++) {
            html.append("<div style='display: flex; align-items: center; flex-direction: ")
                    .append(i % 2 == 0 ? "row" : "column").append("; min-height: 30px'><div>a</div>");
        }
        html.append("<div id='inner'>inner</div>");
        html.append("</div>".repeat(depth));

        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(20),
                () -> layout("", html.toString()));
        assertThat(box("inner").width).isGreaterThan(10);
    }

    @Test
    void valuesThatAreNotValidAreIgnored() {
        layout("#c { display: flex; flex-direction: sideways; justify-content: 12px; gap: -5px; flex-wrap: 3 } "
                        + ".i { flex: -1; flex-grow: x; order: 1.5; flex-basis: -10px; align-self: left }",
                items("width: 100px", "width: 100px"));

        assertThat(box("i1")).isEqualTo(new Rectangle(0, 0, 100, 50));
        assertThat(box("i2")).isEqualTo(new Rectangle(100, 0, 100, 50));
    }

    @Test
    void theFlexShorthandSetsTheThreeProperties() {
        layout("#c { display: flex }",
                items("flex: none; width: 100px", "flex: auto; width: 100px", "flex: 2 1 10%", "flex: 20px"));

        // 600 - 100 - 100 - 60 - 20 = 320 free: one part, two parts and one part of it
        assertThat(box("i1").width).isEqualTo(100);
        assertThat(box("i2").width).isEqualTo(180);
        assertThat(box("i3").width).isEqualTo(220);
        assertThat(box("i4").width).isEqualTo(100);
    }
}
