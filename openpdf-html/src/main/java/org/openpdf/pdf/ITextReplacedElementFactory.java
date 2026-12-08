/*
 * {{{ header & license
 * Copyright (c) 2006 Wisconsin Court System
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public License
 * as published by the Free Software Foundation; either version 2.1
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * }}}
 */
package org.openpdf.pdf;

import org.jspecify.annotations.Nullable;
import org.w3c.dom.Element;
import org.openpdf.extend.FSImage;
import org.openpdf.extend.ReplacedElement;
import org.openpdf.extend.ReplacedElementFactory;
import org.openpdf.extend.UserAgentCallback;
import org.openpdf.layout.LayoutContext;
import org.openpdf.render.BlockBox;
import org.openpdf.simple.extend.FormSubmissionListener;
import org.openpdf.svg.SvgLoader;
import org.openpdf.util.XRLog;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

public class ITextReplacedElementFactory implements ReplacedElementFactory {
    private final ITextOutputDevice _outputDevice;

    private final Map<Element, RadioButtonFormField> _radioButtonsByElem = new HashMap<>();
    private final Map<String, List<RadioButtonFormField>> _radioButtonsByName = new HashMap<>();

    public ITextReplacedElementFactory(ITextOutputDevice outputDevice) {
        _outputDevice = outputDevice;
    }

    @Nullable
    @Override
    public ReplacedElement createReplacedElement(LayoutContext c, BlockBox box,
                                                 UserAgentCallback uac, int cssWidth, int cssHeight) {
        Element e = box.getElement();
        if (e == null) {
            return null;
        }

        String nodeName = e.getNodeName();
        switch (nodeName) {
            case "img" -> {
                String srcAttr = e.getAttribute("src");
                if (!srcAttr.isEmpty() && SvgLoader.isSvg(srcAttr)) {
                    Element svg = loadSvg(uac, srcAttr);
                    return svg == null ? null
                            : SvgReplacedElement.create(svg, cssWidth, cssHeight, c.getDotsPerPixel());
                }
                if (!srcAttr.isEmpty()) {
                    FSImage fsImage = uac.getImageResource(srcAttr).getImage();
                    if (fsImage != null) {
                        if (cssWidth != -1 || cssHeight != -1) {
                            fsImage = fsImage.scale(cssWidth, cssHeight);
                        }
                        return new ITextImageElement(fsImage);
                    }
                }
            }
            case "svg" -> {
                return SvgReplacedElement.create(e, cssWidth, cssHeight, c.getDotsPerPixel());
            }
            case "input" -> {
                String type = e.getAttribute("type");
                return switch (type) {
                    case "hidden" -> new EmptyReplacedElement(1, 1);
                    case "checkbox" -> new CheckboxFormField(c, box, cssWidth, cssHeight);
                    case "radio" -> {
                        RadioButtonFormField result = new RadioButtonFormField(
                                this, c, box, cssWidth, cssHeight);
                        saveResult(e, result);
                        yield result;
                    }
                    default -> new TextFormField(c, box, cssWidth, cssHeight);
                };
            }
            /*
             } else if (nodeName.equals("select")) {//TODO Support select
             return new SelectFormField(c, box, cssWidth, cssHeight);
             } else if (isTextarea(e)) {//TODO Review if this is needed the textarea item prints fine currently
             return new TextAreaFormField(c, box, cssWidth, cssHeight);
             */
            case "bookmark" -> {
                // HACK Add box as named anchor and return placeholder
                if (e.hasAttribute("name")) {
                    String name = e.getAttribute("name");
                    c.addBoxId(name, box);
                    return new BookmarkElement(name);
                }
                return new BookmarkElement(null);
            }
        }

        return null;
    }

    /**
     * Loads the SVG file of an {@code <img>}, or returns {@code null} if it can't be read.
     */
    @Nullable
    private static Element loadSvg(UserAgentCallback uac, String src) {
        try {
            byte[] bytes = SvgLoader.isDataUri(src)
                    ? SvgLoader.decodeDataUri(src)
                    : uac.getBinaryResource(uac.resolveURI(src));
            Element svg = bytes == null ? null : SvgLoader.parse(bytes);
            if (svg == null) {
                XRLog.load(Level.WARNING, "Can't read the SVG image " + abbreviate(src));
            }
            return svg;
        } catch (RuntimeException e) {
            XRLog.load(Level.WARNING, "Can't read the SVG image " + abbreviate(src) + ": " + e.getMessage());
            return null;
        }
    }

    private static String abbreviate(String src) {
        return src.length() > 100 ? src.substring(0, 100) + "..." : src;
    }

    private void saveResult(Element e, RadioButtonFormField result) {
        _radioButtonsByElem.put(e, result);

        String fieldName = result.getFieldName(_outputDevice, e);
        List<RadioButtonFormField> fields = _radioButtonsByName.computeIfAbsent(fieldName, _ -> new ArrayList<>());
        fields.add(result);
    }

    @Override
    public void reset() {
        _radioButtonsByElem.clear();
        _radioButtonsByName.clear();
    }

    @Override
    public void remove(Element e) {
        RadioButtonFormField field = _radioButtonsByElem.remove(e);
        if (field != null) {
            String fieldName = field.getFieldName(_outputDevice, e);
            List<RadioButtonFormField> values = _radioButtonsByName.get(fieldName);
            if (values != null) {
                values.remove(field);
                if (values.isEmpty()) {
                    _radioButtonsByName.remove(fieldName);
                }
            }
        }
    }

    public void remove(String fieldName) {
        List<RadioButtonFormField> values = _radioButtonsByName.get(fieldName);
        if (values != null) {
            for (RadioButtonFormField field : values) {
                _radioButtonsByElem.remove(field.getBox().getElement());
            }
        }

        _radioButtonsByName.remove(fieldName);
    }

    @Nullable
    public List<RadioButtonFormField> getRadioButtons(String name) {
        return _radioButtonsByName.get(name);
    }

    @Override
    public void setFormSubmissionListener(FormSubmissionListener listener) {
        // nothing to do, form submission is handled by pdf readers
    }
}
