package org.openenglish.reader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Strict parser and prompt builder for automatic subtitle translation.
 * The model may translate text, but it must not be allowed to change timing.
 */
public final class JourneyCaptionTranslation {
  public static final int MAX_CUES_PER_REQUEST = 20;
  public static final int MAX_TEXT_LENGTH = 4000;
  private static final int MAX_BATCH_CHARS = 1200;
  private JourneyCaptionTranslation() {}

  public static String prompt(List<JourneySubtitles.Cue> cues, String targetLanguage)
      throws IOException {
    if (cues == null || cues.isEmpty() || cues.size() > MAX_CUES_PER_REQUEST)
      throw new IOException("一次翻译最多包含 20 条字幕");
    if (targetLanguage == null || targetLanguage.trim().isEmpty()
        || targetLanguage.length() > 40 || targetLanguage.indexOf('\n') >= 0)
      throw new IOException("目标语言无效");
    StringBuilder out = new StringBuilder();
    out.append("将以下字幕翻译成").append(targetLanguage.trim())
        .append("。只返回 JSON 数组，每项格式 {\"index\":整数,\"text\":字符串}。")
        .append("保持 index 原样，不要添加解释，不要合并或拆分字幕，不要输出 Markdown。\n");
    int total = 0;
    for (int i = 0; i < cues.size(); i++) {
      String text = cues.get(i).text == null ? "" : cues.get(i).text.trim();
      if (text.isEmpty() || text.length() > MAX_BATCH_CHARS)
        throw new IOException("字幕文字为空或过长");
      total += text.length();
      if (total > MAX_BATCH_CHARS) throw new IOException("本批字幕文字过长");
      out.append(i + 1).append(". ").append(text).append('\n');
    }
    return out.toString();
  }

  public static int batchEnd(List<JourneySubtitles.Cue> source, int start) throws IOException {
    int end = start, chars = 0;
    while (end < source.size() && end - start < MAX_CUES_PER_REQUEST) {
      int length = source.get(end).text.trim().length();
      if (length > MAX_BATCH_CHARS) throw new IOException("单条字幕文字过长");
      if (chars + length > MAX_BATCH_CHARS) break;
      chars += length;
      end++;
    }
    return end;
  }

  /** Accept exactly one JSON array, optionally inside a single Markdown fence. */
  public static List<String> parse(String response, int expected) throws IOException {
    if (response == null || response.length() > 512000 || expected < 1
        || expected > MAX_CUES_PER_REQUEST) throw new IOException("翻译回复为空或过长");
    String body = response.trim();
    if (body.startsWith("```json\n") || body.startsWith("```\n") || body.startsWith("```json\r\n")) {
      if (!body.endsWith("```")) throw new IOException("翻译回复未完整结束");
      body = body.substring(body.indexOf('\n') + 1, body.length() - 3);
    }
    Json input = new Json(body);
    List<String> result = new ArrayList<>(Collections.nCopies(expected, ""));
    input.require('[');
    for (int row = 0; row < expected; row++) {
      if (row > 0) input.require(',');
      input.require('{');
      String key = input.string();
      input.require(':');
      int index;
      String caption;
      if ("index".equals(key)) {
        index = input.index();
        input.require(',');
        if (!"text".equals(input.string())) throw Json.invalid();
        input.require(':');
        caption = input.string();
      } else if ("text".equals(key)) {
        caption = input.string();
        input.require(',');
        if (!"index".equals(input.string())) throw Json.invalid();
        input.require(':');
        index = input.index();
      } else {
        throw Json.invalid();
      }
      input.require('}');
      String translated = caption.replace('\r', ' ').replace('\n', ' ').trim();
      if (index < 1 || index > expected || translated.isEmpty()
          || translated.length() > MAX_TEXT_LENGTH || !result.get(index - 1).isEmpty())
        throw new IOException("翻译回复的编号或文字无效");
      result.set(index - 1, translated);
    }
    input.require(']');
    input.space();
    if (input.pos != input.text.length()) throw Json.invalid();
    return Collections.unmodifiableList(result);
  }

  private static final class Json {
    final String text;
    int pos;
    Json(String text) { this.text = text; }
    static IOException invalid() { return new IOException("字幕翻译不是预期的 JSON 格式"); }
    void space() {
      while (pos < text.length() && " \n\r\t".indexOf(text.charAt(pos)) >= 0) pos++;
    }
    void require(char token) throws IOException {
      space();
      if (pos == text.length() || text.charAt(pos++) != token) throw invalid();
    }
    int index() throws IOException {
      space();
      int start = pos;
      while (pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') pos++;
      if (pos == start || pos - start > 2 || text.charAt(start) == '0') throw invalid();
      return Integer.parseInt(text.substring(start, pos));
    }
    String string() throws IOException {
      require('"');
      StringBuilder out = new StringBuilder();
      while (pos < text.length()) {
        char c = text.charAt(pos++);
        if (c == '"') return out.toString();
        if (c < 0x20) throw invalid();
        if (c != '\\') { out.append(c); continue; }
        if (pos == text.length()) throw invalid();
        char escape = text.charAt(pos++);
        switch (escape) {
          case '"': case '\\': case '/': out.append(escape); break;
          case 'n': out.append('\n'); break;
          case 'r': out.append('\r'); break;
          case 't': out.append('\t'); break;
          case 'b': out.append('\b'); break;
          case 'f': out.append('\f'); break;
          case 'u':
            if (pos + 4 > text.length()) throw invalid();
            int value = 0;
            for (int i = 0; i < 4; i++) {
              int digit = "0123456789abcdefABCDEF".indexOf(text.charAt(pos++));
              if (digit < 0) throw invalid();
              value = (value << 4) | (digit >= 16 ? digit - 6 : digit);
            }
            out.append((char) value);
            break;
          default: throw invalid();
        }
      }
      throw invalid();
    }
  }

  public static List<JourneySubtitles.Cue> apply(
      List<JourneySubtitles.Cue> source, List<String> translations) throws IOException {
    if (source == null || translations == null || source.size() != translations.size())
      throw new IOException("翻译数量与原字幕不一致");
    List<JourneySubtitles.Cue> result = new ArrayList<>();
    for (int i = 0; i < source.size(); i++) {
      String text = translations.get(i);
      if (text == null || text.trim().isEmpty()) throw new IOException("翻译包含空字幕");
      JourneySubtitles.Cue cue = source.get(i);
      result.add(new JourneySubtitles.Cue(cue.startMs, cue.endMs, text.trim()));
    }
    return Collections.unmodifiableList(result);
  }
}
