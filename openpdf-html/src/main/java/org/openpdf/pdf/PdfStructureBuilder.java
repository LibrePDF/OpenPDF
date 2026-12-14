package org.openpdf.pdf;

import org.jspecify.annotations.Nullable;
import org.openpdf.css.constants.CSSName;
import org.openpdf.css.constants.IdentValue;
import org.openpdf.extend.NamespaceHandler;
import org.openpdf.layout.SharedContext;
import org.openpdf.render.BlockBox;
import org.openpdf.render.Box;
import org.openpdf.render.InlineText;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfAnnotation;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfNumber;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfRectangle;
import org.openpdf.text.pdf.PdfString;
import org.openpdf.text.pdf.PdfStructureElement;
import org.openpdf.text.pdf.PdfWriter;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.Text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds the structure tree of a tagged PDF for the document that is rendered, and marks the content of the pages
 * while they are painted.
 *
 * <p>The structure elements are created from the DOM before the first page is painted, so they are in the order of
 * the document, which is the reading order. A structure element of {@code openpdf-core} holds either other structure
 * elements or marked content, so text that stands beside elements gets a structure element of its own: a
 * {@code Span} in a paragraph, a {@code P} in a block. While a page is painted, text, images and list markers are
 * marked as the content of their structure element. All other content, such as backgrounds and borders, is marked
 * as an artifact, and so is the content of the page margins and content that is painted a second time, like a
 * table header that is repeated on the next page. Structure elements that got no content are left out when the
 * document is finished.
 */
final class PdfStructureBuilder {

    private static final PdfName ARTIFACT = new PdfName("Artifact");
    private static final PdfName LAYOUT = new PdfName("Layout");
    private static final PdfName LIST = new PdfName("List");
    private static final PdfName LIST_NUMBERING = new PdfName("ListNumbering");
    private static final PdfName SCOPE = new PdfName("Scope");
    private static final PdfName COL_SPAN = new PdfName("ColSpan");
    private static final PdfName ROW_SPAN = new PdfName("RowSpan");

    /** The role of an element that has no structure element: its content belongs to the element around it. */
    private static final PdfName TRANSPARENT = new PdfName("Transparent");
    /** The role of an element that is not part of the structure, with all that is in it. */
    private static final PdfName SKIPPED = new PdfName("Skipped");

    private static final Map<String, PdfName> ROLES = new HashMap<>();

    static {
        for (String name : List.of("head", "script", "style", "input", "select", "textarea", "button")) {
            ROLES.put(name, SKIPPED);
        }
        for (String name : List.of("body", "span", "a", "b", "i", "em", "strong", "u", "s", "small", "big", "sub",
                "sup", "code", "kbd", "samp", "var", "tt", "abbr", "cite", "q", "font", "label", "br")) {
            ROLES.put(name, TRANSPARENT);
        }
        for (String name : List.of("div", "nav", "aside", "header", "footer", "main", "address", "figure",
                "figcaption", "form", "fieldset", "dl", "dt", "dd", "center")) {
            ROLES.put(name, PdfName.DIV);
        }
        ROLES.put("p", PdfName.P);
        ROLES.put("pre", PdfName.P);
        ROLES.put("h1", PdfName.H1);
        ROLES.put("h2", PdfName.H2);
        ROLES.put("h3", PdfName.H3);
        ROLES.put("h4", PdfName.H4);
        ROLES.put("h5", PdfName.H5);
        ROLES.put("h6", PdfName.H6);
        ROLES.put("blockquote", PdfName.BLOCKQUOTE);
        ROLES.put("section", PdfName.SECT);
        ROLES.put("article", PdfName.ART);
        ROLES.put("ul", PdfName.L);
        ROLES.put("ol", PdfName.L);
        ROLES.put("menu", PdfName.L);
        ROLES.put("dir", PdfName.L);
        ROLES.put("li", PdfName.LI);
        ROLES.put("table", PdfName.TABLE);
        ROLES.put("caption", PdfName.CAPTION);
        ROLES.put("thead", PdfName.THEAD);
        ROLES.put("tbody", PdfName.TBODY);
        ROLES.put("tfoot", PdfName.TFOOT);
        ROLES.put("tr", PdfName.TABLEROW);
        ROLES.put("th", PdfName.TH);
        ROLES.put("td", PdfName.TD);
    }

    /** The value of the attribute ListNumbering for the list style types that have one. */
    private static final Map<IdentValue, String> LIST_NUMBERINGS = Map.ofEntries(
            Map.entry(IdentValue.DISC, "Disc"),
            Map.entry(IdentValue.CIRCLE, "Circle"),
            Map.entry(IdentValue.SQUARE, "Square"),
            Map.entry(IdentValue.DECIMAL, "Decimal"),
            Map.entry(IdentValue.DECIMAL_LEADING_ZERO, "Decimal"),
            Map.entry(IdentValue.UPPER_ROMAN, "UpperRoman"),
            Map.entry(IdentValue.LOWER_ROMAN, "LowerRoman"),
            Map.entry(IdentValue.UPPER_ALPHA, "UpperAlpha"),
            Map.entry(IdentValue.UPPER_LATIN, "UpperAlpha"),
            Map.entry(IdentValue.LOWER_ALPHA, "LowerAlpha"),
            Map.entry(IdentValue.LOWER_LATIN, "LowerAlpha"));

    private static final Set<PdfName> TABLE_CELLS = Set.of(PdfName.TH, PdfName.TD);

    /** The row groups, rows and cells of a table. */
    private static final Set<PdfName> ROW_GROUPS = Set.of(PdfName.THEAD, PdfName.TBODY, PdfName.TFOOT);

    private static final Set<PdfName> TABLE_PARTS = Set.of(PdfName.THEAD, PdfName.TBODY, PdfName.TFOOT,
            PdfName.TABLEROW, PdfName.TH, PdfName.TD);

    /** The kind of the roles that do not hold text and inline elements, which is the kind of all other roles. */
    private static final Map<PdfName, Kind> KINDS = new HashMap<>();

    static {
        for (PdfName role : List.of(PdfName.DOCUMENT, PdfName.DIV, PdfName.SECT, PdfName.ART,
                PdfName.BLOCKQUOTE)) {
            KINDS.put(role, Kind.GROUP);
        }
        for (PdfName role : List.of(PdfName.TD, PdfName.TH, PdfName.LBODY)) {
            KINDS.put(role, Kind.CELL);
        }
        for (PdfName role : List.of(PdfName.TABLE, PdfName.THEAD, PdfName.TBODY, PdfName.TFOOT,
                PdfName.TABLEROW, PdfName.L, PdfName.LI)) {
            KINDS.put(role, Kind.STRUCTURE);
        }
        KINDS.put(PdfName.FIGURE, Kind.FIGURE);
    }

    /** What a structure element may hold, which decides where the text of its element goes. */
    private enum Kind {
        /** Holds blocks: text gets a paragraph. */
        GROUP,
        /** Holds text, or blocks when there is more than text: text beside elements gets a paragraph. */
        CELL,
        /** Holds text and inline elements: text beside elements gets a span. */
        PARAGRAPH,
        /** Holds only other structure elements, like a table row. */
        STRUCTURE,
        /** Holds the content of a replaced element. */
        FIGURE
    }

    private static final class StructNode {
        private final PdfName role;
        private final Kind kind;
        @Nullable
        private final StructNode parent;
        private final PdfStructureElement element;
        @Nullable
        private List<StructNode> kids;
        /** Whether the element or one of its descendants has content. */
        private boolean live;
        /** The element for content of this element that had no element of its own when the tree was built. */
        @Nullable
        private StructNode fallback;

        private StructNode(PdfStructureElement element, PdfName role, @Nullable StructNode parent) {
            this.element = element;
            this.role = role;
            this.kind = kindOf(role);
            this.parent = parent;
            if (parent != null) {
                if (parent.kids == null) {
                    parent.kids = new ArrayList<>();
                }
                parent.kids.add(this);
            }
        }

        private boolean isLeaf() {
            return kids == null;
        }
    }

    /** A child of an element that matters for the structure: a text node, or an element with a role. */
    private record Item(Node node, @Nullable PdfName role) {
        private boolean isText() {
            return role == null;
        }

        private boolean isBlock() {
            return role != null && !role.equals(PdfName.LINK) && !role.equals(PdfName.FIGURE);
        }
    }

    private final SharedContext sharedContext;
    private final NamespaceHandler handler;
    private final PdfDictionary paginationProperties = new PdfDictionary();
    private final StructNode root;
    /** Whether the row groups of a table get a structure element. PDF 1.4, the base of PDF/A-1, has none for them. */
    private final boolean rowGroups;
    private final Map<Node, StructNode> textNodes = new IdentityHashMap<>();
    private final Map<Element, StructNode> elementNodes = new IdentityHashMap<>();
    private final Map<Element, StructNode> labels = new IdentityHashMap<>();
    /** The texts, list markers and figures that are painted already. They are artifacts when painted again. */
    private final Set<Object> painted = Collections.newSetFromMap(new IdentityHashMap<>());

    /** The structure element of the content that is painted now, or null if that content is an artifact. */
    @Nullable
    private StructNode current;
    private boolean repeated;
    private boolean pagination;
    private int depth;

    PdfStructureBuilder(PdfWriter writer, SharedContext sharedContext, Document document) {
        this.sharedContext = sharedContext;
        this.handler = sharedContext.getNamespaceHandler();
        this.rowGroups = !writer.isPdfA1();
        paginationProperties.put(PdfName.TYPE, new PdfName("Pagination"));

        Element rootElement = document.getDocumentElement();
        root = new StructNode(new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT),
                PdfName.DOCUMENT, null);
        elementNodes.put(rootElement, root);
        String language = handler.getLang(rootElement);
        if (writer.getLanguage() == null && language != null && !language.isBlank()) {
            writer.setLanguage(language.trim());
        }
        if (writer.getTabs() == null) {
            // the tab order of the annotations of a page follows the structure
            writer.setTabs(PdfName.S);
        }
        fill(rootElement, root);
    }

    // ---- building the tree

    private static Kind kindOf(PdfName role) {
        return KINDS.getOrDefault(role, Kind.PARAGRAPH);
    }

    private StructNode newNode(StructNode parent, PdfName role) {
        return new StructNode(new PdfStructureElement(parent.element, role), role, parent);
    }

    private PdfName roleOf(Element element) {
        if (handler.isImageElement(element)) {
            // an image with an empty alternative text is decoration
            return element.hasAttribute("alt") && element.getAttribute("alt").isBlank() ? SKIPPED : PdfName.FIGURE;
        }
        if (handler.getLinkUri(element) != null) {
            return PdfName.LINK;
        }
        String name = localName(element);
        if (name.equals("svg")) {
            return description(element) == null ? SKIPPED : PdfName.FIGURE;
        }
        PdfName role = ROLES.get(name);
        if (role != null) {
            return role;
        }
        IdentValue display = sharedContext.getStyle(element).getIdent(CSSName.DISPLAY);
        boolean inline = display == IdentValue.INLINE || display == IdentValue.INLINE_BLOCK
                || display == IdentValue.INLINE_TABLE || display == IdentValue.NONE;
        return inline ? TRANSPARENT : PdfName.DIV;
    }

    private static String localName(Element element) {
        String name = element.getLocalName() == null ? element.getNodeName() : element.getLocalName();
        return name.toLowerCase(Locale.ROOT);
    }

    /**
     * Collects the text nodes and the elements with a role that are in the node, in the order of the document.
     * An element without a role is replaced by what is in it.
     */
    private void collect(Node parent, List<Item> items) {
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Text) {
                items.add(new Item(child, null));
            } else if (child instanceof Element element) {
                PdfName role = roleOf(element);
                if (role == TRANSPARENT) {
                    collect(element, items);
                } else if (role != SKIPPED) {
                    items.add(new Item(element, role));
                }
            }
        }
    }

    private void fill(Element element, StructNode node) {
        List<Item> items = new ArrayList<>();
        collect(element, items);
        switch (node.kind) {
            case PARAGRAPH -> fillInline(items, 0, items.size(), node);
            case GROUP, CELL -> fillBlock(items, node);
            case STRUCTURE -> fillStructure(items, node);
            default -> {
                // a figure holds only the content of its replaced element
            }
        }
    }

    private void fillStructure(List<Item> items, StructNode node) {
        items.removeIf(Item::isText);
        if (node.role.equals(PdfName.TABLE)) {
            // HTML 4 has the footer of a table before its body
            items.sort(Comparator.comparingInt(PdfStructureBuilder::tableOrder));
        }
        for (Item item : items) {
            build(item, node);
        }
    }

    private static int tableOrder(Item item) {
        if (PdfName.CAPTION.equals(item.role())) {
            return 0;
        }
        if (PdfName.THEAD.equals(item.role())) {
            return 1;
        }
        return PdfName.TFOOT.equals(item.role()) ? 3 : 2;
    }

    /** Fills an element that holds text: the text is its content, or the content of spans if it also has elements. */
    private void fillInline(List<Item> items, int from, int to, StructNode node) {
        boolean elements = false;
        for (int i = from; i < to; i++) {
            elements |= !items.get(i).isText();
        }
        StructNode span = null;
        for (int i = from; i < to; i++) {
            Item item = items.get(i);
            if (!item.isText()) {
                span = null;
                build(item, node);
            } else if (elements) {
                if (span == null) {
                    span = newNode(node, PdfName.SPAN);
                }
                textNodes.put(item.node(), span);
            } else {
                textNodes.put(item.node(), node);
            }
        }
    }

    /** Fills an element that holds blocks: text and inline elements that follow each other become a paragraph. */
    private void fillBlock(List<Item> items, StructNode node) {
        int size = items.size();
        if (node.kind == Kind.CELL && items.stream().allMatch(Item::isText)) {
            fillInline(items, 0, size, node);
            return;
        }
        int i = 0;
        while (i < size) {
            if (items.get(i).isBlock()) {
                build(items.get(i++), node);
                continue;
            }
            int end = i;
            boolean paragraph = false;
            while (end < size && !items.get(end).isBlock()) {
                Item item = items.get(end++);
                paragraph |= item.isText() ? !isWhitespace(item.node()) : PdfName.LINK.equals(item.role());
            }
            if (paragraph) {
                fillInline(items, i, end, newNode(node, PdfName.P));
            } else {
                // figures, and white space that is not rendered
                for (int k = i; k < end; k++) {
                    if (!items.get(k).isText()) {
                        build(items.get(k), node);
                    }
                }
            }
            i = end;
        }
    }

    private static boolean isWhitespace(Node text) {
        String data = text.getNodeValue();
        return data == null || data.isBlank();
    }

    private void build(Item item, StructNode parent) {
        Element element = (Element) item.node();
        PdfName role = item.role();
        if (PdfName.LI.equals(role)) {
            StructNode list = parent.role.equals(PdfName.L) ? parent : newNode(parent, PdfName.L);
            StructNode listItem = newNode(list, PdfName.LI);
            setLanguage(element, listItem);
            labels.put(element, newNode(listItem, PdfName.LBL));
            StructNode body = newNode(listItem, PdfName.LBODY);
            elementNodes.put(element, body);
            fill(element, body);
            return;
        }
        if (!rowGroups && ROW_GROUPS.contains(role)) {
            // the rows of the row group are rows of the table
            elementNodes.put(element, parent);
            fill(element, parent);
            return;
        }
        StructNode node = newNode(parent, role);
        elementNodes.put(element, node);
        setLanguage(element, node);
        if (node.kind == Kind.FIGURE) {
            String description = description(element);
            if (description != null) {
                node.element.put(PdfName.ALT, new PdfString(description, PdfObject.TEXT_UNICODE));
            }
        } else if (role.equals(PdfName.TH) || role.equals(PdfName.TD)) {
            setTableAttributes(element, node);
        }
        fill(element, node);
    }

    private static void setLanguage(Element element, StructNode node) {
        String language = element.getAttribute("lang");
        if (language.isBlank()) {
            language = element.getAttribute("xml:lang");
        }
        if (!language.isBlank()) {
            node.element.put(PdfName.LANG, new PdfString(language.trim()));
        }
    }

    /** Returns the alternative text of an image, or null if it has none. */
    @Nullable
    private static String description(Element element) {
        for (String attribute : List.of("alt", "aria-label", "title")) {
            String value = element.getAttribute(attribute);
            if (!value.isBlank()) {
                return value.trim();
            }
        }
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element title && localName(title).equals("title")
                    && !title.getTextContent().isBlank()) {
                return normalize(title.getTextContent());
            }
        }
        return null;
    }

    private static String normalize(String text) {
        return text.trim().replaceAll("\\s+", " ");
    }

    private static void setTableAttributes(Element cell, StructNode node) {
        PdfDictionary attributes = new PdfDictionary();
        if (node.role.equals(PdfName.TH)) {
            attributes.put(SCOPE, new PdfName(isColumnHeader(cell) ? "Column" : "Row"));
        }
        int colSpan = span(cell, "colspan");
        if (colSpan > 1) {
            attributes.put(COL_SPAN, new PdfNumber(colSpan));
        }
        int rowSpan = span(cell, "rowspan");
        if (rowSpan > 1) {
            attributes.put(ROW_SPAN, new PdfNumber(rowSpan));
        }
        if (attributes.size() > 0) {
            attributes.put(PdfName.O, PdfName.TABLE);
            node.element.put(PdfName.A, attributes);
        }
    }

    /**
     * Tells whether a header cell is the header of its column. That is what its scope attribute says, and
     * otherwise it is the header of its column if all cells of its row are header cells.
     */
    private static boolean isColumnHeader(Element cell) {
        String scope = cell.getAttribute("scope").trim().toLowerCase(Locale.ROOT);
        if (scope.startsWith("row")) {
            return false;
        }
        if (scope.startsWith("col")) {
            return true;
        }
        Node row = cell.getParentNode();
        for (Node sibling = row.getFirstChild(); sibling != null; sibling = sibling.getNextSibling()) {
            if (sibling instanceof Element element && localName(element).equals("td")) {
                return false;
            }
        }
        return true;
    }

    private static int span(Element cell, String attribute) {
        try {
            return Integer.parseInt(cell.getAttribute(attribute).trim());
        } catch (NumberFormatException _) {
            return 1;
        }
    }

    // ---- marking the content of a page

    /**
     * Sets whether the content that is painted from now on is in the margins of the page. Such content is an
     * artifact of the pagination.
     */
    void setPagination(boolean pagination) {
        this.pagination = pagination;
    }

    /**
     * Starts painting a text. The text is marked when it is drawn, see {@link #open(PdfContentByte)}.
     */
    void beginText(InlineText text) {
        current = null;
        repeated = false;
        if (pagination) {
            return;
        }
        if (painted.add(text)) {
            current = nodeOf(text);
        } else {
            repeated = true;
        }
    }

    /** Starts painting the marker of a list item, which is the content of the label of that item. */
    void beginListMarker(BlockBox box) {
        current = null;
        repeated = false;
        StructNode label = box.getElement() == null ? null : labels.get(box.getElement());
        if (pagination || label == null) {
            return;
        }
        if (painted.add(label)) {
            current = label;
            setListNumbering(label, box);
        } else {
            repeated = true;
        }
    }

    /** Ends a text or a list marker. */
    void endContent() {
        current = null;
        repeated = false;
    }

    /**
     * Starts painting a replaced element. All that is painted until {@link #endReplaced(PdfContentByte)} is the
     * content of the figure of the element, or an artifact if the element is not a figure.
     *
     * @param bounds the place of the element on the page
     */
    void beginReplaced(BlockBox box, Rectangle bounds, PdfContentByte page) {
        current = null;
        repeated = false;
        StructNode figure = box.getElement() == null ? null : elementNodes.get(box.getElement());
        if (!pagination && figure != null && figure.kind == Kind.FIGURE) {
            if (painted.add(figure)) {
                current = figure;
                PdfDictionary attributes = new PdfDictionary();
                attributes.put(PdfName.O, LAYOUT);
                attributes.put(PdfName.BBOX, new PdfRectangle(bounds));
                figure.element.put(PdfName.A, attributes);
            } else {
                repeated = true;
            }
        }
        open(page);
    }

    void endReplaced(PdfContentByte page) {
        close(page);
        endContent();
    }

    /**
     * Starts a marked content sequence for content that is painted next, unless one is open. The sequence
     * belongs to the structure element of the content that is painted, or it is an artifact.
     */
    void open(PdfContentByte page) {
        if (depth++ > 0) {
            return;
        }
        if (current != null) {
            page.beginMarkedContentSequence(current.element);
            markLive(current);
        } else if (pagination || repeated) {
            page.beginMarkedContentSequence(ARTIFACT, paginationProperties, true);
        } else {
            page.beginMarkedContentSequence(ARTIFACT);
        }
    }

    /**
     * Ends the marked content sequence that {@link #open(PdfContentByte)} started.
     */
    void close(PdfContentByte page) {
        if (--depth == 0) {
            page.endMarkedContentSequence();
        }
    }

    /**
     * Makes a link annotation accessible: it gets a description, and it becomes part of the structure element
     * of its link.
     */
    void tagLink(Element element, PdfAnnotation annotation, String uri) {
        annotation.put(PdfName.CONTENTS, new PdfString(describeLink(element, uri), PdfObject.TEXT_UNICODE));
        StructNode link = elementNodes.get(element);
        if (link != null && link.role.equals(PdfName.LINK)) {
            link.element.addAnnotation(annotation);
            markLive(link);
        }
    }

    private String describeLink(Element link, String uri) {
        String title = link.getAttribute("title");
        if (!title.isBlank()) {
            return title.trim();
        }
        String text = normalize(link.getTextContent());
        if (!text.isEmpty()) {
            return text;
        }
        String image = describeImage(link);
        return image == null ? uri : image;
    }

    @Nullable
    private String describeImage(Node parent) {
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element element) {
                String description = handler.isImageElement(element) ? description(element) : describeImage(element);
                if (description != null) {
                    return description;
                }
            }
        }
        return null;
    }

    /** Returns the structure element that holds the text, or null if the text is an artifact. */
    @Nullable
    private StructNode nodeOf(InlineText text) {
        Text textNode = text.getTextNode();
        StructNode node = textNode == null ? null : textNodes.get(textNode);
        if (node != null) {
            return node;
        }
        if (textNode != null && isWhitespace(textNode)) {
            // white space between blocks or images, which is not part of a paragraph
            return null;
        }
        // generated content, and text that had no element when the tree was built
        for (Box box = text.getParent(); box != null; box = box.getParent()) {
            for (Node ancestor = box.getElement(); ancestor != null; ancestor = ancestor.getParentNode()) {
                node = elementNodes.get(ancestor);
                if (node != null) {
                    return contentNodeOf(node);
                }
            }
        }
        return contentNodeOf(root);
    }

    /** Returns the element that holds content of the node that has no element of its own. */
    private StructNode contentNodeOf(StructNode node) {
        if (node.isLeaf() && node.kind != Kind.GROUP && node.kind != Kind.STRUCTURE) {
            return node;
        }
        if (node.fallback == null) {
            PdfName role = PdfName.P;
            if (node.kind == Kind.PARAGRAPH) {
                role = PdfName.SPAN;
            } else if (node.role.equals(PdfName.TABLEROW)) {
                role = PdfName.TD;
            }
            node.fallback = newNode(node, role);
        }
        return node.fallback;
    }

    private void setListNumbering(StructNode label, BlockBox box) {
        StructNode list = label.parent == null ? null : label.parent.parent;
        if (list == null || list.element.get(PdfName.A) != null) {
            return;
        }
        String numbering = LIST_NUMBERINGS.get(box.getStyle().getIdent(CSSName.LIST_STYLE_TYPE));
        if (numbering != null) {
            PdfDictionary attributes = new PdfDictionary();
            attributes.put(PdfName.O, LIST);
            attributes.put(LIST_NUMBERING, new PdfName(numbering));
            list.element.put(PdfName.A, attributes);
        }
    }

    private static void markLive(StructNode node) {
        for (StructNode ancestor = node; ancestor != null && !ancestor.live; ancestor = ancestor.parent) {
            ancestor.live = true;
        }
    }

    // ---- finishing the tree

    /**
     * Removes the structure elements that got no content, for example those of elements that are not displayed
     * or that are shown in the page margins. Must be called before the document is closed.
     */
    void finish() {
        prune(root, false);
    }

    /**
     * @param keepParts whether the kids that are row groups, rows or cells are kept without content, which keeps
     *                  a table with an empty cell regular
     */
    private void prune(StructNode node, boolean keepParts) {
        if (node.kids == null) {
            return;
        }
        Set<PdfObject> removed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (StructNode kid : node.kids) {
            boolean part = keepParts && TABLE_PARTS.contains(kid.role);
            if (kid.live || part) {
                prune(kid, kid.role.equals(PdfName.TABLE) || part && !TABLE_CELLS.contains(kid.role));
            } else {
                removed.add(kid.element);
            }
        }
        if (!removed.isEmpty()) {
            removeKids(node.element, removed);
        }
    }

    private static void removeKids(PdfStructureElement element, Set<PdfObject> removed) {
        PdfArray kids = element.getAsArray(PdfName.K);
        if (kids == null) {
            return;
        }
        PdfArray kept = new PdfArray();
        for (int i = 0; i < kids.size(); i++) {
            PdfObject kid = kids.getPdfObject(i);
            if (!removed.contains(kid)) {
                kept.add(kid);
            }
        }
        if (kept.isEmpty()) {
            element.remove(PdfName.K);
        } else {
            element.put(PdfName.K, kept);
        }
    }
}
