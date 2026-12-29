package org.opencommerce.catalog.helper;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

public final class ProductHtmlSanitizer {

    private static final Safelist SAFELIST = new Safelist()
            .addTags(
                    "p", "br", "strong", "b", "em", "i", "u", "s",
                    "ul", "ol", "li",
                    "h2", "h3", "h4",
                    "blockquote", "a", "span", "hr",
                    "table", "thead", "tbody", "tr", "th", "td")
            .addAttributes("a", "href")
            .addProtocols("a", "href", "http", "https", "mailto")
            .addEnforcedAttribute("a", "rel", "noopener noreferrer");

    private static final Document.OutputSettings OUTPUT_SETTINGS =
            new Document.OutputSettings().prettyPrint(false);

    private ProductHtmlSanitizer() {
    }

    public static String sanitize(String rawHtml) {
        if (rawHtml == null || rawHtml.isBlank()) {
            return null;
        }
        String cleaned = Jsoup.clean(rawHtml, "", SAFELIST, OUTPUT_SETTINGS).strip();
        return cleaned.isEmpty() ? null : cleaned;
    }
}
