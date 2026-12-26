package com.jobautomation.discovery.sources;

import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.parser.Parser;
import org.jsoup.select.NodeVisitor;

/**
 * Turns the HTML of a job description into plain text. Job text is untrusted: nothing here is ever kept as HTML,
 * and the UI shows it as text only.
 */
public final class HtmlText {

  private static final Set<String> BLOCKS = Set.of("p", "div", "li", "ul", "ol", "h1", "h2", "h3", "h4", "h5", "h6", "tr", "section", "br", "table");
  static final int MAX_CHARS = 60_000;

  private HtmlText() {}

  /** Greenhouse returns the description HTML escaped once more ("&lt;p&gt;"): unescape, then convert. */
  public static String fromEscapedHtml(String escaped) {
    if (escaped == null) return null;
    return toPlainText(Parser.unescapeEntities(escaped, false));
  }

  private static final Set<String> PARAGRAPHS = Set.of("p", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "table");

  public static String toPlainText(String html) {
    if (html == null || html.isBlank()) return null;
    Document doc = Jsoup.parse(html);
    StringBuilder out = new StringBuilder();
    doc.body().traverse(new NodeVisitor() {
      @Override
      public void head(Node node, int depth) {
        if (node instanceof TextNode text) {
          out.append(text.text());
        } else if (node instanceof Element el) {
          String name = el.normalName();
          if (name.equals("br")) {
            out.append('\n');
          } else if (BLOCKS.contains(name)) {
            ensureLineBreaks(out, 1);
            if (name.equals("li")) out.append("• ");
          }
        }
      }

      @Override
      public void tail(Node node, int depth) {
        if (node instanceof Element el && BLOCKS.contains(el.normalName()) && !el.normalName().equals("br")) {
          ensureLineBreaks(out, PARAGRAPHS.contains(el.normalName()) ? 2 : 1);
        }
      }
    });
    String text = out.toString().replace(' ', ' ').replaceAll("[ \\t]+", " ").replaceAll(" ?\\n ?", "\n").replaceAll("\\n{3,}", "\n\n").strip();
    if (text.isEmpty()) return null;
    return text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) + "\n[text shortened]" : text;
  }

  /** Makes the text end with at least {@code count} line breaks, without adding more than needed. */
  private static void ensureLineBreaks(StringBuilder out, int count) {
    if (out.isEmpty()) return;
    int have = 0;
    for (int i = out.length() - 1; i >= 0 && out.charAt(i) == '\n' && have < count; i--) have++;
    for (int i = have; i < count; i++) out.append('\n');
  }
}
