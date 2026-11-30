/*
 * $Id: HtmlWriter.java 4065 2009-09-16 23:09:11Z psoares33 $
 *
 * Copyright 1999, 2000, 2001, 2002 by Bruno Lowagie.
 *
 * The contents of this file are subject to the Mozilla Public License Version 1.1
 * (the "License"); you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.mozilla.org/MPL/
 *
 * Software distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTY OF ANY KIND, either express or implied. See the License
 * for the specific language governing rights and limitations under the License.
 *
 * The Original Code is 'iText, a free JAVA-PDF library'.
 *
 * The Initial Developer of the Original Code is Bruno Lowagie. Portions created by
 * the Initial Developer are Copyright (C) 1999, 2000, 2001, 2002 by Bruno Lowagie.
 * All Rights Reserved.
 * Co-Developer of the code is Paulo Soares. Portions created by the Co-Developer
 * are Copyright (C) 2000, 2001, 2002 by Paulo Soares. All Rights Reserved.
 *
 * Contributor(s): all the names of the contributors are added in the source code
 * where applicable.
 *
 * Alternatively, the contents of this file may be used under the terms of the
 * LGPL license (the "GNU LIBRARY GENERAL PUBLIC LICENSE"), in which case the
 * provisions of LGPL are applicable instead of those above.  If you wish to
 * allow use of your version of this file only under the terms of the LGPL
 * License and not to allow others to use your version of this file under
 * the MPL, indicate your decision by deleting the provisions above and
 * replace them with the notice and other provisions required by the LGPL.
 * If you do not delete the provisions above, a recipient may use your version
 * of this file under either the MPL or the GNU LIBRARY GENERAL PUBLIC LICENSE
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the MPL as stated above or under the terms of the GNU
 * Library General Public License as published by the Free Software Foundation;
 * either version 2 of the License, or any later version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU LIBRARY GENERAL PUBLIC LICENSE for more
 * details.
 *
 * If you didn't download this code from the following link, you should check if
 * you aren't using an obsolete version:
 * https://github.com/LibrePDF/OpenPDF
 */

package org.openpdf.text.html;

import static org.openpdf.text.error_messages.MessageLocalization.getComposedMessage;

import org.openpdf.text.Anchor;
import org.openpdf.text.Annotation;
import org.openpdf.text.BadElementException;
import org.openpdf.text.Cell;
import org.openpdf.text.Chunk;
import org.openpdf.text.DocWriter;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.ExceptionConverter;
import org.openpdf.text.Font;
import org.openpdf.text.Header;
import org.openpdf.text.HeaderFooter;
import org.openpdf.text.Image;
import org.openpdf.text.List;
import org.openpdf.text.ListItem;
import org.openpdf.text.MarkedObject;
import org.openpdf.text.MarkedSection;
import org.openpdf.text.Meta;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.Row;
import org.openpdf.text.Section;
import org.openpdf.text.SimpleTable;
import org.openpdf.text.Table;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPRow;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.xml.XMLUtil;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.EmptyStackException;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.Map;
import java.util.Properties;
import java.util.Stack;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A <CODE>DocWriter</CODE> class for HTML.
 * <p>
 * An <CODE>HtmlWriter</CODE> can be added as a <CODE>DocListener</CODE> to a certain <CODE>Document</CODE> by getting
 * an instance. Every <CODE>Element</CODE> added to the original <CODE>Document</CODE> will be written to the
 * <CODE>OutputStream</CODE> of this <CODE>HtmlWriter</CODE>.
 * <p>
 * Example:
 * <BLOCKQUOTE><PRE>
 * // creation of the document with a certain size and certain margins Document document = new Document(PageSize.A4, 50,
 * 50, 50, 50); try { // this will write HTML to the Standard OutputStream
 * <STRONG>HtmlWriter.getInstance(document, System.out);</STRONG>
 * // this will write HTML to a file called text.html
 * <STRONG>HtmlWriter.getInstance(document, new FileOutputStream("text.html"));</STRONG>
 * // this will write HTML to for instance the OutputStream of a HttpServletResponse-object
 * <STRONG>HtmlWriter.getInstance(document, response.getOutputStream());</STRONG>
 * } catch(DocumentException de) { System.err.println(de.getMessage()); } // this will close the document and all the
 * OutputStreams listening to it
 * <STRONG>document.close();</STRONG>
 * </PRE></BLOCKQUOTE>
 */
public class HtmlWriter extends DocWriter {

    private static final Logger LOGGER = Logger.getLogger(HtmlWriter.class.getName());

    // static membervariables (tags)

    /**
     * This is a possible HTML-tag.
     */
    public static final byte[] BEGINCOMMENT = getISOBytes("<!-- ");

    /**
     * This is a possible HTML-tag.
     */
    public static final byte[] ENDCOMMENT = getISOBytes(" -->");

    /**
     * This is a possible HTML-tag.
     */
    public static final String NBSP = "&nbsp;";

    // membervariables

    /**
     * This is the current font of the HTML.
     */
    protected Stack<Font> currentfont = new Stack<>();

    /**
     * This is the standard font of the HTML.
     */
    protected Font standardfont = new Font();

    /**
     * This is a path for images.
     */
    protected String imagepath = null;

    /**
     * Stores the page number.
     */
    protected int pageN = 0;

    /**
     * This is the textual part of a header
     */
    protected HeaderFooter header = null;

    /**
     * This is the textual part of the footer
     */
    protected HeaderFooter footer = null;

    /**
     * Store the markup properties of a MarkedObject.
     */
    protected Properties markup = new Properties();

    /**
     * Whether the date and time of writing are written as a comment in the head of the document.
     */
    private boolean creationDateWritten = true;

    // constructor

    /**
     * Constructs a <CODE>HtmlWriter</CODE>.
     *
     * @param doc The <CODE>Document</CODE> that has to be written as HTML
     * @param os  The <CODE>OutputStream</CODE> the writer has to write to.
     */

    protected HtmlWriter(Document doc, OutputStream os) {
        super(doc, os);

        document.addDocListener(this);
        this.pageN = document.getPageNumber();
        try {
            os.write(getISOBytes("<!DOCTYPE html>"));
            os.write(NEWLINE);
            os.write(LT);
            os.write(getISOBytes(HtmlTags.HTML));
            os.write(GT);
            os.write(NEWLINE);
            os.write(TAB);
            os.write(LT);
            os.write(getISOBytes(HtmlTags.HEAD));
            os.write(GT);
            os.write(NEWLINE);
            os.write(TAB);
            os.write(TAB);
            os.write(getISOBytes("<meta charset=\"UTF-8\" />"));
        } catch (IOException ioe) {
            throw new ExceptionConverter(ioe);
        }
    }

    // get an instance of the HtmlWriter

    /**
     * Gets an instance of the <CODE>HtmlWriter</CODE>.
     *
     * @param document The <CODE>Document</CODE> that has to be written
     * @param os       The <CODE>OutputStream</CODE> the writer has to write to.
     * @return a new <CODE>HtmlWriter</CODE>
     */
    public static HtmlWriter getInstance(Document document, OutputStream os) {
        return new HtmlWriter(document, os);
    }

    // implementation of the DocListener methods

    /**
     * Signals that an new page has to be started.
     *
     * @return <CODE>true</CODE> if this action succeeded, <CODE>false</CODE> if not.
     */
    @Override
    public boolean newPage() {
        try {
            writeStart(HtmlTags.DIV);
            write(" ");
            write(HtmlTags.STYLE);
            write("=\"");
            writeCssProperty(Markup.CSS_KEY_PAGE_BREAK_BEFORE, Markup.CSS_VALUE_ALWAYS);
            write("\" /");
            os.write(GT);
        } catch (IOException ioe) {
            throw new ExceptionConverter(ioe);
        }
        return true;
    }

    /**
     * Signals that an <CODE>Element</CODE> was added to the <CODE>Document</CODE>.
     *
     * @param element a high level object that has to be translated to HTML
     * @return <CODE>true</CODE> if the element was added, <CODE>false</CODE> if not.
     * @throws DocumentException when a document isn't open yet, or has been closed
     */
    @Override
    public boolean add(Element element) throws DocumentException {
        if (pause) {
            return false;
        }
        if (open && !element.isContent()) {
            throw new DocumentException(
                    getComposedMessage("the.document.is.open.you.can.only.add.elements.with.content"));
        }
        try {
            switch (element.type()) {
                case Element.HEADER:
                    try {
                        Header header = (Header) element;
                        if (HtmlTags.STYLESHEET.equals(header.getName())) {
                            writeLink(header);
                        } else if (HtmlTags.JAVASCRIPT.equals(header.getName())) {
                            writeJavaScript(header);
                        } else {
                            writeHeader(header);
                        }
                    } catch (ClassCastException ignored) {
                    }
                    return true;
                case Element.SUBJECT:
                case Element.KEYWORDS:
                case Element.AUTHOR:
                    Meta meta = (Meta) element;
                    writeHeader(meta);
                    return true;
                case Element.TITLE:
                    addTabs(2);
                    writeStart(HtmlTags.TITLE);
                    os.write(GT);
                    addTabs(3);
                    write(HtmlEncoder.encode(((Meta) element).getContent()));
                    addTabs(2);
                    writeEnd(HtmlTags.TITLE);
                    return true;
                case Element.CREATOR:
                    writeComment("Creator: " + HtmlEncoder.encode(((Meta) element).getContent()));
                    return true;
                case Element.PRODUCER:
                    writeComment("Producer: " + HtmlEncoder.encode(((Meta) element).getContent()));
                    return true;
                case Element.CREATIONDATE:
                    writeComment("Creationdate: " + HtmlEncoder.encode(((Meta) element).getContent()));
                    return true;
                case Element.MARKED:
                    if (element instanceof MarkedSection) {
                        MarkedSection ms = (MarkedSection) element;
                        addTabs(1);
                        writeStart(HtmlTags.DIV);
                        writeMarkupAttributes(ms.getMarkupAttributes());
                        os.write(GT);
                        MarkedObject mo = ((MarkedSection) element).getTitle();
                        if (mo != null) {
                            markup = mo.getMarkupAttributes();
                            mo.process(this);
                        }
                        ms.process(this);
                        writeEnd(HtmlTags.DIV);
                        return true;
                    } else {
                        MarkedObject mo = (MarkedObject) element;
                        markup = mo.getMarkupAttributes();
                        return mo.process(this);
                    }
                default:
                    write(element, 2);
                    return true;
            }
        } catch (IOException ioe) {
            throw new ExceptionConverter(ioe);
        }
    }

    /**
     * Signals that the <CODE>Document</CODE> has been opened and that
     * <CODE>Elements</CODE> can be added.
     * <p>
     * The <CODE>HEAD</CODE>-section of the HTML-document is written.
     */
    @Override
    public void open() {
        super.open();
        try {
            writeComment(Document.getVersion());
            if (creationDateWritten) {
                writeComment("CreationDate: " + new Date());
            }
            addTabs(1);
            writeEnd(HtmlTags.HEAD);
            addTabs(1);
            writeStart(HtmlTags.BODY);
            if (document.leftMargin() > 0) {
                write(HtmlTags.LEFTMARGIN, String.valueOf(document.leftMargin()));
            }
            if (document.rightMargin() > 0) {
                write(HtmlTags.RIGHTMARGIN, String.valueOf(document.rightMargin()));
            }
            if (document.topMargin() > 0) {
                write(HtmlTags.TOPMARGIN, String.valueOf(document.topMargin()));
            }
            if (document.bottomMargin() > 0) {
                write(HtmlTags.BOTTOMMARGIN, String.valueOf(document.bottomMargin()));
            }
            if (pageSize.getBackgroundColor() != null) {
                write(HtmlTags.BACKGROUNDCOLOR, HtmlEncoder.encode(pageSize.getBackgroundColor()));
            }
            if (document.getJavaScript_onLoad() != null) {
                write(HtmlTags.JAVASCRIPT_ONLOAD, HtmlEncoder.encode(document.getJavaScript_onLoad()));
            }
            if (document.getJavaScript_onUnLoad() != null) {
                write(HtmlTags.JAVASCRIPT_ONUNLOAD, HtmlEncoder.encode(document.getJavaScript_onUnLoad()));
            }
            if (document.getHtmlStyleClass() != null) {
                writeAttribute(Markup.HTML_ATTR_CSS_CLASS, document.getHtmlStyleClass());
            }
            os.write(GT);
            initHeader(); // line added by David Freels
        } catch (IOException ioe) {
            throw new ExceptionConverter(ioe);
        }
    }

    /**
     * Signals that the <CODE>Document</CODE> was closed and that no other
     * <CODE>Elements</CODE> will be added.
     */
    @Override
    public void close() {
        try {
            initFooter(); // line added by David Freels
            addTabs(1);
            writeEnd(HtmlTags.BODY);
            os.write(NEWLINE);
            writeEnd(HtmlTags.HTML);
            super.close();
        } catch (IOException ioe) {
            throw new ExceptionConverter(ioe);
        }
    }

    // some protected methods

    /**
     * Adds the header to the top of the <CODE>Document</CODE>
     */
    protected void initHeader() {
        if (header != null) {
            try {
                add(header.paragraph());
            } catch (Exception e) {
                throw new ExceptionConverter(e);
            }
        }
    }

    /**
     * Adds the header to the top of the <CODE>Document</CODE>
     */
    protected void initFooter() {
        if (footer != null) {
            try {
                // Set the page number. HTML has no notion of a page, so it should always
                // add up to 1
                footer.setPageNumber(pageN + 1);
                add(footer.paragraph());
            } catch (Exception e) {
                throw new ExceptionConverter(e);
            }
        }
    }

    /**
     * Writes a Metatag in the header.
     *
     * @param meta the element that has to be written
     * @throws IOException on error
     */
    protected void writeHeader(Meta meta) throws IOException {
        addTabs(2);
        writeStart(HtmlTags.META);
        switch (meta.type()) {
            case Element.HEADER:
                writeAttribute(HtmlTags.NAME, meta.getName());
                break;
            case Element.SUBJECT:
                write(HtmlTags.NAME, HtmlTags.SUBJECT);
                break;
            case Element.KEYWORDS:
                write(HtmlTags.NAME, HtmlTags.KEYWORDS);
                break;
            case Element.AUTHOR:
                write(HtmlTags.NAME, HtmlTags.AUTHOR);
                break;
        }
        write(HtmlTags.CONTENT, HtmlEncoder.encode(meta.getContent()));
        writeEnd();
    }

    /**
     * Writes a link in the header.
     *
     * @param header the element that has to be written
     * @throws IOException on error
     */
    protected void writeLink(Header header) throws IOException {
        addTabs(2);
        writeStart(HtmlTags.LINK);
        writeAttribute(HtmlTags.REL, header.getName());
        write(HtmlTags.TYPE, HtmlTags.TEXT_CSS);
        writeAttribute(HtmlTags.REFERENCE, header.getContent());
        writeEnd();
    }

    /**
     * Writes a JavaScript section or, if the markup attribute HtmlTags.URL is set, a JavaScript reference in the
     * header.
     *
     * @param header the element that has to be written
     * @throws IOException on error
     */
    protected void writeJavaScript(Header header) throws IOException {
        addTabs(2);
        writeStart(HtmlTags.SCRIPT);
        write(HtmlTags.LANGUAGE, HtmlTags.JAVASCRIPT);
        if (!markup.isEmpty()) {
            /* JavaScript reference example:
             *
             * <script language="JavaScript" src="/myPath/MyFunctions.js"/>
             */
            writeMarkupAttributes(markup);
            os.write(GT);
            writeEnd(HtmlTags.SCRIPT);
        } else {
            /* JavaScript coding convention:
             *
             * <script language="JavaScript" type="text/javascript">
             * <!--
             * // ... JavaScript methods ...
             * //-->
             * </script>
             */
            write(HtmlTags.TYPE, Markup.HTML_VALUE_JAVASCRIPT);
            os.write(GT);
            addTabs(2);
            write(new String(BEGINCOMMENT) + "\n");
            // the script ends at the first end tag, so there must be none in it
            write(header.getContent().replace("</", "<\\/"));
            addTabs(2);
            write("//" + new String(ENDCOMMENT));
            addTabs(2);
            writeEnd(HtmlTags.SCRIPT);
        }
    }

    /**
     * Writes some comment.
     * <p>
     * This method writes some comment.
     *
     * @param comment the comment that has to be written
     * @throws IOException on error
     */
    protected void writeComment(String comment) throws IOException {
        addTabs(2);
        os.write(BEGINCOMMENT);
        // two hyphens in a row would let the text end the comment
        write(comment.replaceAll("-(?=-)", "- "));
        os.write(ENDCOMMENT);
    }

    /**
     * Writes text in the character set that the document declares, UTF-8.
     *
     * @param string the text
     * @throws IOException thrown when an I/O operation fails
     */
    @Override
    protected void write(String string) throws IOException {
        os.write(string.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Writes markup attributes. The characters that could end the attribute or the tag are escaped in the values.
     *
     * @param markup the attributes to write, which are removed from the collection
     * @return true, if writing the markup attributes succeeded
     * @throws IOException thrown when an I/O operation fails
     */
    @Override
    protected boolean writeMarkupAttributes(Properties markup) throws IOException {
        if (markup == null) {
            return false;
        }
        for (String name : markup.stringPropertyNames()) {
            writeAttribute(name, markup.getProperty(name));
        }
        markup.clear();
        return true;
    }

    // public methods

    /**
     * Sets whether the date and time of writing are written as a comment in the head of the document. Switch it off
     * to get the same output every time. Call this before the document is opened.
     *
     * @param creationDateWritten <CODE>false</CODE> to leave the comment out
     */
    public void setCreationDateWritten(boolean creationDateWritten) {
        this.creationDateWritten = creationDateWritten;
    }

    /**
     * Changes the standardfont.
     *
     * @param standardfont The font
     */
    public void setStandardFont(Font standardfont) {
        this.standardfont = standardfont;
    }

    /**
     * Checks if a given font is the same as the font that was last used.
     *
     * @param font the font of an object
     * @return true if the font differs
     */
    public boolean isOtherFont(Font font) {
        try {
            Font cFont = currentfont.peek();
            return cFont.compareTo(font) != 0;
        } catch (EmptyStackException ese) {
            return standardfont.compareTo(font) != 0;
        }
    }

    /**
     * Sets the basepath for images.
     * <p>
     * This is especially useful if you add images using a file, rather than an URL. In PDF there is no problem, since
     * the images are added inline, but in HTML it is sometimes necessary to use a relative path or a special path to
     * some images directory.
     *
     * @param imagepath the new imagepath
     */
    public void setImagepath(String imagepath) {
        this.imagepath = imagepath;
    }

    /**
     * Resets the imagepath.
     */
    public void resetImagepath() {
        imagepath = null;
    }

    /**
     * Changes the header of this document.
     *
     * @param header the new header
     */
    @Override
    public void setHeader(HeaderFooter header) {
        this.header = header;
    }

    /**
     * Changes the footer of this document.
     *
     * @param footer the new footer
     */
    @Override
    public void setFooter(HeaderFooter footer) {
        this.footer = footer;
    }

    /**
     * Signals that a <CODE>String</CODE> was added to the <CODE>Document</CODE>.
     *
     * @param string a String to add to the HTML
     * @return <CODE>true</CODE> if the string was added, <CODE>false</CODE> if not.
     */
    public boolean add(String string) {
        if (pause) {
            return false;
        }
        try {
            write(string);
            return true;
        } catch (IOException ioe) {
            throw new ExceptionConverter(ioe);
        }
    }

    /**
     * Writes the HTML representation of an element.
     *
     * @param element the element
     * @param indent  the indentation
     * @throws IOException thrown when an I/O operation fails
     */
    protected void write(Element element, int indent) throws IOException {
        Properties styleAttributes;
        switch (element.type()) {
            case Element.MARKED: {
                try {
                    add(element);
                } catch (DocumentException e) {
                    LOGGER.log(Level.WARNING, "Could not add a marked element to the HTML document", e);
                }
                return;
            }
            case Element.CHUNK: {
                Chunk chunk = (Chunk) element;
                // if the chunk contains an image, return the image representation
                Image image = chunk.getImage();
                if (image != null) {
                    write(image, indent);
                    return;
                }

                if (chunk.isEmpty()) {
                    return;
                }
                Map<String, Object> attributes = chunk.getChunkAttributes();
                if (attributes != null && attributes.get(Chunk.NEWPAGE) != null) {
                    return;
                }
                boolean tag = isOtherFont(chunk.getFont()) || !markup.isEmpty();
                if (tag) {
                    // start span tag
                    addTabs(indent);
                    writeStart(HtmlTags.SPAN);
                    if (isOtherFont(chunk.getFont())) {
                        write(chunk.getFont(), null);
                    }
                    writeMarkupAttributes(markup);
                    os.write(GT);
                }
                if (attributes != null && attributes.get(Chunk.SUBSUPSCRIPT) != null) {
                    // start sup or sub tag
                    if ((Float) attributes.get(Chunk.SUBSUPSCRIPT) > 0) {
                        writeStart(HtmlTags.SUP);
                    } else {
                        writeStart(HtmlTags.SUB);
                    }
                    os.write(GT);
                }
                // contents
                write(HtmlEncoder.encode(chunk.getContent()));
                if (attributes != null && attributes.get(Chunk.SUBSUPSCRIPT) != null) {
                    // end sup or sub tag
                    os.write(LT);
                    os.write(FORWARD);
                    if ((Float) attributes.get(Chunk.SUBSUPSCRIPT) > 0) {
                        write(HtmlTags.SUP);
                    } else {
                        write(HtmlTags.SUB);
                    }
                    os.write(GT);
                }
                if (tag) {
                    // end tag
                    writeEnd(Markup.HTML_TAG_SPAN);
                }
                return;
            }
            case Element.PHRASE: {
                Phrase phrase = (Phrase) element;
                styleAttributes = new Properties();
                styleAttributes.setProperty(Markup.CSS_KEY_DISPLAY, Markup.CSS_VALUE_GRID);
                if (phrase.hasLeading()) {
                    styleAttributes.setProperty(Markup.CSS_KEY_LINEHEIGHT, phrase.getLeading() + "pt");
                }

                // start tag
                addTabs(indent);
                writeStart(Markup.HTML_TAG_SPAN);
                writeMarkupAttributes(markup);
                write(phrase.getFont(), styleAttributes);
                os.write(GT);
                currentfont.push(phrase.getFont());
                // contents
                for (Object o : phrase) {
                    write((Element) o, indent + 1);
                }
                // end tag
                addTabs(indent);
                writeEnd(Markup.HTML_TAG_SPAN);
                currentfont.pop();
                return;
            }
            case Element.ANCHOR: {
                Anchor anchor = (Anchor) element;
                styleAttributes = new Properties();
                styleAttributes.setProperty(Markup.CSS_KEY_DISPLAY, Markup.CSS_VALUE_GRID);
                if (anchor.hasLeading()) {
                    styleAttributes.setProperty(Markup.CSS_KEY_LINEHEIGHT, anchor.getLeading() + "pt");
                }

                // start tag
                addTabs(indent);
                writeStart(HtmlTags.ANCHOR);
                if (anchor.getName() != null) {
                    writeAttribute(HtmlTags.NAME, anchor.getName());
                }
                if (anchor.getReference() != null) {
                    writeAttribute(HtmlTags.REFERENCE, anchor.getReference());
                }
                writeMarkupAttributes(markup);
                write(anchor.getFont(), styleAttributes);
                os.write(GT);
                currentfont.push(anchor.getFont());
                // contents
                for (Object o : anchor) {
                    write((Element) o, indent + 1);
                }
                // end tag
                addTabs(indent);
                writeEnd(HtmlTags.ANCHOR);
                currentfont.pop();
                return;
            }
            case Element.PARAGRAPH: {
                Paragraph paragraph = (Paragraph) element;
                styleAttributes = new Properties();
                styleAttributes.setProperty(Markup.CSS_KEY_DISPLAY, Markup.CSS_VALUE_GRID);
                if (paragraph.hasLeading()) {
                    styleAttributes.setProperty(Markup.CSS_KEY_LINEHEIGHT, paragraph.getTotalLeading() + "pt");
                }

                // start tag
                addTabs(indent);
                writeStart(HtmlTags.DIV);
                writeMarkupAttributes(markup);
                String alignment = HtmlEncoder.getAlignment(paragraph.getAlignment());
                if (!"".equals(alignment)) {
                    write(HtmlTags.ALIGN, alignment);
                }
                write(paragraph.getFont(), styleAttributes);
                os.write(GT);
                currentfont.push(paragraph.getFont());
                // contents
                for (Object o : paragraph) {
                    write((Element) o, indent + 1);
                }
                // end tag
                addTabs(indent);
                writeEnd(HtmlTags.DIV);
                currentfont.pop();
                return;
            }
            case Element.SECTION:
            case Element.CHAPTER: {
                // part of the start tag + contents
                writeSection((Section) element, indent);
                return;
            }
            case Element.LIST: {
                List list = (List) element;
                // start tag
                addTabs(indent);
                if (list.isNumbered()) {
                    writeStart(HtmlTags.ORDEREDLIST);
                } else {
                    writeStart(HtmlTags.UNORDEREDLIST);
                }
                writeMarkupAttributes(markup);
                os.write(GT);
                // contents
                for (Object o : list.getItems()) {
                    write((Element) o, indent + 1);
                }
                // end tag
                addTabs(indent);
                if (list.isNumbered()) {
                    writeEnd(HtmlTags.ORDEREDLIST);
                } else {
                    writeEnd(HtmlTags.UNORDEREDLIST);
                }
                return;
            }
            case Element.LISTITEM: {
                ListItem listItem = (ListItem) element;
                styleAttributes = new Properties();
                if (listItem.hasLeading()) {
                    styleAttributes.setProperty(Markup.CSS_KEY_LINEHEIGHT, listItem.getTotalLeading() + "pt");
                }

                // start tag
                addTabs(indent);
                writeStart(HtmlTags.LISTITEM);
                writeMarkupAttributes(markup);
                write(listItem.getFont(), styleAttributes);
                os.write(GT);
                currentfont.push(listItem.getFont());
                // contents
                for (Object o : listItem) {
                    write((Element) o, indent + 1);
                }
                // end tag
                addTabs(indent);
                writeEnd(HtmlTags.LISTITEM);
                currentfont.pop();
                return;
            }
            case Element.CELL: {
                Cell cell = (Cell) element;

                // start tag
                addTabs(indent);
                if (cell.isHeader()) {
                    writeStart(HtmlTags.HEADERCELL);
                } else {
                    writeStart(HtmlTags.CELL);
                }
                writeMarkupAttributes(markup);
                if (cell.getBorderWidth() != Rectangle.UNDEFINED) {
                    write(HtmlTags.BORDERWIDTH, String.valueOf(cell.getBorderWidth()));
                }
                if (cell.getBorderColor() != null) {
                    write(HtmlTags.BORDERCOLOR, HtmlEncoder.encode(cell.getBorderColor()));
                }
                if (cell.getBackgroundColor() != null) {
                    write(HtmlTags.BACKGROUNDCOLOR, HtmlEncoder.encode(cell.getBackgroundColor()));
                }
                String alignment = HtmlEncoder.getAlignment(cell.getHorizontalAlignment());
                if (!"".equals(alignment)) {
                    write(HtmlTags.HORIZONTALALIGN, alignment);
                }
                alignment = HtmlEncoder.getAlignment(cell.getVerticalAlignment());
                if (!"".equals(alignment)) {
                    write(HtmlTags.VERTICALALIGN, alignment);
                }
                if (cell.getWidthAsString() != null) {
                    write(HtmlTags.WIDTH, cell.getWidthAsString());
                }
                if (cell.getColspan() != 1) {
                    write(HtmlTags.COLSPAN, String.valueOf(cell.getColspan()));
                }
                if (cell.getRowspan() != 1) {
                    write(HtmlTags.ROWSPAN, String.valueOf(cell.getRowspan()));
                }
                if (cell.getMaxLines() == 1) {
                    write(HtmlTags.STYLE, "white-space: nowrap;");
                }
                os.write(GT);
                // contents
                if (cell.isEmpty()) {
                    write(NBSP);
                } else {
                    for (Iterator i = cell.getElements(); i.hasNext(); ) {
                        write((Element) i.next(), indent + 1);
                    }
                }
                // end tag
                addTabs(indent);
                if (cell.isHeader()) {
                    writeEnd(HtmlTags.HEADERCELL);
                } else {
                    writeEnd(HtmlTags.CELL);
                }
                return;
            }
            case Element.ROW: {
                Row row = (Row) element;

                // start tag
                addTabs(indent);
                writeStart(HtmlTags.ROW);
                writeMarkupAttributes(markup);
                os.write(GT);
                // contents
                Element cell;
                for (int i = 0; i < row.getColumns(); i++) {
                    if ((cell = row.getCell(i)) != null) {
                        write(cell, indent + 1);
                    }
                }
                // end tag
                addTabs(indent);
                writeEnd(HtmlTags.ROW);
                return;
            }
            case Element.TABLE: {
                Table table;
                try {
                    table = (Table) element;
                } catch (ClassCastException cce) {
                    try {
                        table = ((SimpleTable) element).createTable();
                    } catch (BadElementException e) {
                        throw new ExceptionConverter(e);
                    }
                }
                table.complete();
                // start tag
                addTabs(indent);
                writeStart(HtmlTags.TABLE);
                writeMarkupAttributes(markup);
                os.write(SPACE);
                write(HtmlTags.WIDTH);
                os.write(EQUALS);
                os.write(QUOTE);
                write(String.valueOf(table.getWidth()));
                if (!table.isLocked()) {
                    write("%");
                }
                os.write(QUOTE);
                String alignment = HtmlEncoder.getAlignment(table.getAlignment());
                if (!"".equals(alignment)) {
                    write(HtmlTags.ALIGN, alignment);
                }
                write(HtmlTags.CELLPADDING, String.valueOf(table.getPadding()));
                write(HtmlTags.CELLSPACING, String.valueOf(table.getSpacing()));
                if (table.getBorderWidth() != Rectangle.UNDEFINED) {
                    write(HtmlTags.BORDERWIDTH, String.valueOf(table.getBorderWidth()));
                }
                if (table.getBorderColor() != null) {
                    write(HtmlTags.BORDERCOLOR, HtmlEncoder.encode(table.getBorderColor()));
                }
                if (table.getBackgroundColor() != null) {
                    write(HtmlTags.BACKGROUNDCOLOR, HtmlEncoder.encode(table.getBackgroundColor()));
                }
                os.write(GT);
                // contents
                Row row;
                for (Iterator iterator = table.iterator(); iterator.hasNext(); ) {
                    row = (Row) iterator.next();
                    write(row, indent + 1);
                }
                // end tag
                addTabs(indent);
                writeEnd(HtmlTags.TABLE);
                return;
            }
            case Element.PTABLE: {
                writePdfPTable((PdfPTable) element, indent);
                return;
            }
            case Element.ANNOTATION: {
                Annotation annotation = (Annotation) element;
                writeComment(annotation.title() + ": " + annotation.content());
                return;
            }
            case Element.IMGRAW:
            case Element.JPEG:
            case Element.JPEG2000:
            case Element.IMGTEMPLATE: {
                Image image = (Image) element;
                String path = imageSource(image);
                if (path == null) {
                    return;
                }

                // start tag
                addTabs(indent);
                writeStart(HtmlTags.IMAGE);
                writeAttribute(HtmlTags.URL, path);
                if ((image.getAlignment() & Image.RIGHT) > 0) {
                    write(HtmlTags.ALIGN, HtmlTags.ALIGN_RIGHT);
                } else if ((image.getAlignment() & Image.MIDDLE) > 0) {
                    write(HtmlTags.ALIGN, HtmlTags.ALIGN_MIDDLE);
                } else {
                    write(HtmlTags.ALIGN, HtmlTags.ALIGN_LEFT);
                }
                if (image.getAlt() != null) {
                    writeAttribute(HtmlTags.ALT, image.getAlt());
                }
                write(HtmlTags.PLAINWIDTH, String.valueOf(image.getScaledWidth()));
                write(HtmlTags.PLAINHEIGHT, String.valueOf(image.getScaledHeight()));
                writeMarkupAttributes(markup);
                writeEnd();
                return;
            }

            default:
        }
    }

    /**
     * Gets what is written as the source of an image: its URL, changed by the image path if one is set, or the
     * image itself as a data URL if it is a JPEG image that was created from bytes.
     *
     * @param image the image
     * @return the source, or <CODE>null</CODE> if the image has no URL and cannot be written into the document
     */
    private String imageSource(Image image) {
        if (image.getUrl() == null) {
            if (image.getOriginalType() == Image.ORIGINAL_JPEG && image.getOriginalData() != null) {
                return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(image.getOriginalData());
            }
            return null;
        }
        String path = image.getUrl().toString();
        if (imagepath != null) {
            if (path.indexOf('/') > 0) {
                path = imagepath + path.substring(path.lastIndexOf('/') + 1);
            } else {
                path = imagepath + path;
            }
        }
        return path;
    }

    /**
     * Writes a <CODE>PdfPTable</CODE> as an HTML table.
     *
     * @param table  the table
     * @param indent the indentation
     * @throws IOException thrown when an I/O operation fails
     */
    private void writePdfPTable(PdfPTable table, int indent) throws IOException {
        addTabs(indent);
        writeStart(HtmlTags.TABLE);
        writeMarkupAttributes(markup);
        if (table.isLockedWidth()) {
            write(HtmlTags.WIDTH, String.valueOf(table.getTotalWidth()));
        } else {
            write(HtmlTags.WIDTH, table.getWidthPercentage() + "%");
        }
        String alignment = HtmlEncoder.getAlignment(table.getHorizontalAlignment());
        if (!"".equals(alignment)) {
            write(HtmlTags.ALIGN, alignment);
        }
        ArrayList<PdfPRow> rows = table.getRows();
        if (hasBorders(rows)) {
            write(HtmlTags.BORDERWIDTH, "1");
        }
        write(HtmlTags.CELLSPACING, "0");
        os.write(GT);
        for (int k = 0; k < rows.size(); k++) {
            PdfPRow row = rows.get(k);
            if (row == null) {
                continue;
            }
            addTabs(indent + 1);
            writeStart(HtmlTags.ROW);
            os.write(GT);
            for (PdfPCell cell : row.getCells()) {
                // a position that a cell of another row or column spans has no cell of its own
                if (cell != null) {
                    writePdfPCell(cell, k < table.getHeaderRows(), indent + 2);
                }
            }
            addTabs(indent + 1);
            writeEnd(HtmlTags.ROW);
        }
        addTabs(indent);
        writeEnd(HtmlTags.TABLE);
    }

    private static boolean hasBorders(ArrayList<PdfPRow> rows) {
        for (PdfPRow row : rows) {
            if (row == null) {
                continue;
            }
            for (PdfPCell cell : row.getCells()) {
                if (cell != null && cell.getBorder() != Rectangle.NO_BORDER && cell.getBorderWidth() > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private void writePdfPCell(PdfPCell cell, boolean header, int indent) throws IOException {
        String tag = header ? HtmlTags.HEADERCELL : HtmlTags.CELL;
        addTabs(indent);
        writeStart(tag);
        writePdfPCellAttributes(cell);
        os.write(GT);
        writePdfPCellContent(cell, indent + 1);
        addTabs(indent);
        writeEnd(tag);
    }

    private void writePdfPCellAttributes(PdfPCell cell) throws IOException {
        if (cell.getBackgroundColor() != null) {
            write(HtmlTags.BACKGROUNDCOLOR, HtmlEncoder.encode(cell.getBackgroundColor()));
        }
        writeAlignment(HtmlTags.HORIZONTALALIGN, cell.getHorizontalAlignment());
        writeAlignment(HtmlTags.VERTICALALIGN, cell.getVerticalAlignment());
        if (cell.getColspan() != 1) {
            write(HtmlTags.COLSPAN, String.valueOf(cell.getColspan()));
        }
        if (cell.getRowspan() != 1) {
            write(HtmlTags.ROWSPAN, String.valueOf(cell.getRowspan()));
        }
        if (cell.isNoWrap()) {
            write(HtmlTags.STYLE, "white-space: nowrap;");
        }
    }

    private void writeAlignment(String attribute, int alignment) throws IOException {
        String value = HtmlEncoder.getAlignment(alignment);
        if (!value.isEmpty()) {
            write(attribute, value);
        }
    }

    /**
     * Writes what a cell holds: a table, an image, the elements that were added to it, or its phrase.
     */
    private void writePdfPCellContent(PdfPCell cell, int indent) throws IOException {
        java.util.List<?> elements = cell.getCompositeElements();
        if (cell.getTable() != null) {
            writePdfPTable(cell.getTable(), indent);
        } else if (cell.getImage() != null) {
            write(cell.getImage(), indent);
        } else if (elements != null && !elements.isEmpty()) {
            for (Object element : elements) {
                write((Element) element, indent);
            }
        } else if (cell.getPhrase() != null && !cell.getPhrase().isEmpty()) {
            write(cell.getPhrase(), indent);
        } else {
            write(NBSP);
        }
    }

    /**
     * Writes the HTML representation of a section.
     *
     * @param section the section to write
     * @param indent  the indentation
     * @throws IOException thrown when an I/O operation fails
     */
    protected void writeSection(Section section, int indent) throws IOException {
        if (section.getTitle() != null) {
            int depth = section.getDepth() - 1;
            if (depth > 5) {
                depth = 5;
            }
            Properties styleAttributes = new Properties();
            styleAttributes.setProperty(Markup.CSS_KEY_DISPLAY, Markup.CSS_VALUE_GRID);
            if (section.getTitle().hasLeading()) {
                styleAttributes.setProperty(Markup.CSS_KEY_LINEHEIGHT, section.getTitle().getTotalLeading() + "pt");
            }
            // start tag
            addTabs(indent);
            writeStart(HtmlTags.H[depth]);
            write(section.getTitle().getFont(), styleAttributes);
            String alignment = HtmlEncoder.getAlignment(section.getTitle().getAlignment());
            if (!"".equals(alignment)) {
                write(HtmlTags.ALIGN, alignment);
            }
            writeMarkupAttributes(markup);
            os.write(GT);
            currentfont.push(section.getTitle().getFont());
            // contents
            for (Object o : section.getTitle()) {
                write((Element) o, indent + 1);
            }
            // end tag
            addTabs(indent);
            writeEnd(HtmlTags.H[depth]);
            currentfont.pop();
        }
        for (Object o : section) {
            write((Element) o, indent);
        }
    }

    /**
     * Writes the representation of a <CODE>Font</CODE>.
     *
     * @param font            a <CODE>Font</CODE>
     * @param styleAttributes the style of the font
     * @throws IOException thrown when an I/O operation fails
     */
    protected void write(Font font, Properties styleAttributes) throws IOException {
        if (font == null || !isOtherFont(font)) {
            return;
        }
        write(" ");
        write(HtmlTags.STYLE);
        write("=\"");
        if (styleAttributes != null) {
            String key;
            for (Enumeration e = styleAttributes.propertyNames(); e.hasMoreElements(); ) {
                key = (String) e.nextElement();
                writeCssProperty(key, styleAttributes.getProperty(key));
            }
        }
        if (isOtherFont(font)) {
            writeCssProperty(Markup.CSS_KEY_FONTFAMILY, font.getFamilyname());

            if (font.getSize() != Font.UNDEFINED) {
                writeCssProperty(Markup.CSS_KEY_FONTSIZE, font.getSize() + "pt");
            }
            if (font.getColor() != null) {
                writeCssProperty(Markup.CSS_KEY_COLOR, HtmlEncoder.encode(font.getColor()));
            }

            int fontstyle = font.getStyle();
            BaseFont bf = font.getBaseFont();
            if (bf != null) {
                String ps = bf.getPostscriptFontName().toLowerCase();
                if (ps.contains("bold")) {
                    if (fontstyle == Font.UNDEFINED) {
                        fontstyle = 0;
                    }
                    fontstyle |= Font.BOLD;
                }
                if (ps.contains("italic") || ps.contains("oblique")) {
                    if (fontstyle == Font.UNDEFINED) {
                        fontstyle = 0;
                    }
                    fontstyle |= Font.ITALIC;
                }
            }
            if (fontstyle != Font.UNDEFINED && fontstyle != Font.NORMAL) {
                switch (fontstyle & Font.BOLDITALIC) {
                    case Font.BOLD:
                        writeCssProperty(Markup.CSS_KEY_FONTWEIGHT, Markup.CSS_VALUE_BOLD);
                        break;
                    case Font.ITALIC:
                        writeCssProperty(Markup.CSS_KEY_FONTSTYLE, Markup.CSS_VALUE_ITALIC);
                        break;
                    case Font.BOLDITALIC:
                        writeCssProperty(Markup.CSS_KEY_FONTWEIGHT, Markup.CSS_VALUE_BOLD);
                        writeCssProperty(Markup.CSS_KEY_FONTSTYLE, Markup.CSS_VALUE_ITALIC);
                        break;
                }

                // a property can only be given once, so both decorations go into one value
                boolean underline = (fontstyle & Font.UNDERLINE) > 0;
                boolean strikethru = (fontstyle & Font.STRIKETHRU) > 0;
                if (underline && strikethru) {
                    writeCssProperty(Markup.CSS_KEY_TEXTDECORATION,
                            Markup.CSS_VALUE_UNDERLINE + " " + Markup.CSS_VALUE_LINETHROUGH);
                } else if (underline) {
                    writeCssProperty(Markup.CSS_KEY_TEXTDECORATION, Markup.CSS_VALUE_UNDERLINE);
                } else if (strikethru) {
                    writeCssProperty(Markup.CSS_KEY_TEXTDECORATION, Markup.CSS_VALUE_LINETHROUGH);
                }
            }
        }
        write("\"");
    }

    /**
     * Writes an attribute with a value that is not markup: the characters that could end the attribute or the tag are
     * escaped.
     *
     * @param key   the name of the attribute
     * @param value the value of the attribute
     * @throws IOException thrown when an I/O operation fails
     */
    private void writeAttribute(String key, String value) throws IOException {
        write(key, XMLUtil.escapeXML(value, true));
    }

    /**
     * Writes out a CSS property in a style attribute. The value cannot end the property, the attribute or the tag:
     * semicolons are left out and the characters that are special in an attribute are escaped.
     *
     * @param prop  a CSS property
     * @param value the value of the CSS property
     * @throws IOException thrown when an I/O operation fails
     */
    protected void writeCssProperty(String prop, String value) throws IOException {
        String safe = value == null ? "" : XMLUtil.escapeXML(value.replace(";", ""), true);
        write(prop + ": " + safe + "; ");
    }
}
