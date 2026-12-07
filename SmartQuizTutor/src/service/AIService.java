package service;

import exception.AIServiceException;
import exception.NotesTooLongException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Base64;
import model.Question;
import model.Quiz;
import model.StudySet;

/** Talks to the ILMU API (OpenAI-compatible chat completions) with Java's built-in HttpClient. */
public class AIService {
    public static final String DEFAULT_URL = "https://api.ilmu.ai/v1/chat/completions";
    private static final Duration TIMEOUT = Duration.ofSeconds(100); // ILMU stops requests at ~110 s

    private final Config config;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    public AIService(Config config) {
        this.config = config;
    }

    // ---------- call 1: notes, call 2: a quiz (both read the original lecture files) ----------

    /** notesText (may be null) plus any number of PDFs (may be empty). Returns the raw reply for AIResponseParser.parseNotes. */
    public String generateNotes(String notesText, byte[][] pdfs, String focus) throws AIServiceException, NotesTooLongException {
        return ask(notesPrompt(focus), notesText, pdfs, 0.3);
    }

    /**
     * Same sources as generateNotes. counts = {MCQ, TF, SA} lines wanted; avoid = questions already written
     * (empty for the first call). Returns the raw reply for AIResponseParser.parseQuiz.
     */
    public String generateQuiz(String notesText, byte[][] pdfs, int[] counts, String difficulty, String focus,
                               String avoid) throws AIServiceException, NotesTooLongException {
        return ask(quizPrompt(counts, difficulty, focus, avoid), notesText, pdfs,
                avoid == null || avoid.isBlank() ? 0.3 : 0.9); // top-ups: more variety, so they stop repeating questions
    }

    private String ask(String system, String notesText, byte[][] pdfs, double temperature) throws AIServiceException, NotesTooLongException {
        if (pdfs == null || pdfs.length == 0) {
            return send(config.get("TEXT_MODEL", "ilmu-mini-v3.3"), system, jsonString(notesText), temperature);
        }
        return send(config.get("VISION_MODEL", "ilmu-vision-v1.3"), system, pdfContent(notesText, pdfs), temperature);
    }

    /** JSON content array: one text part, then one part per PDF (as a data URI). */
    public static String pdfContent(String notesText, byte[][] pdfs) {
        boolean hasText = notesText != null && !notesText.isBlank();
        String intro = pdfs.length == 1 && !hasText ? "Lecture notes attached."
                : "The lecture notes are in " + pdfs.length + " attached PDF file(s)" + (hasText ? " and the text below" : "")
                  + ". Use ALL of them.";
        StringBuilder sb = new StringBuilder("[{\"type\":\"text\",\"text\":").append(jsonString(intro)).append("}");
        for (byte[] pdf : pdfs) {
            String dataUri = "data:application/pdf;base64," + Base64.getEncoder().encodeToString(pdf);
            sb.append(",{\"type\":\"image_url\",\"image_url\":{\"url\":").append(jsonString(dataUri)).append("}}");
        }
        // text notes go after the PDFs: placed before them, the model tended to ignore the PDFs
        if (hasText) sb.append(",{\"type\":\"text\",\"text\":").append(jsonString("Text notes:\n" + notesText)).append("}");
        return sb.append("]").toString();
    }

    private static String focusPart(String focus) {
        return focus == null || focus.isBlank() ? "" : " (focus only on: " + focus.trim() + ")";
    }

    static String notesPrompt(String focus) {
        return "You are a university study tutor. Using ONLY the lecture notes provided" + focusPart(focus) + ",\n"
                + "write a one-page revision summary that covers every topic in them.\n\n"
                + "Reply in EXACTLY this format, nothing else:\n"
                + AIResponseParser.NOTES + "\n"
                + "<bullet points starting with \"- \", grouped under \"## Topic\" headings>";
    }

    public static String quizPrompt(int[] mix, String difficulty, String focus, String avoid) {
        int n = mix[0] + mix[1] + mix[2];
        String[] names = {"MCQ", "TF", "SA"};
        String skip = "";
        for (int t = 0; t < 3; t++) if (mix[t] == 0) skip += " Do NOT write any " + names[t] + " lines.";
        if (avoid != null && !avoid.isBlank()) {
            skip += "\nThese questions already exist; write DIFFERENT ones (no repeats):\n" + avoid.trim();
        }
        return "You are a university examiner. Using ONLY the lecture notes provided" + focusPart(focus) + ",\n"
                + "write an exam-style quiz at " + difficulty.toLowerCase() + " difficulty, spread across all the topics.\n\n"
                + "Reply in EXACTLY this format, nothing else:\n"
                + AIResponseParser.QUIZ + "\n"
                + "<exactly " + n + " lines: " + mix[0] + " MCQ, " + mix[1] + " TF, " + mix[2] + " SA lines, one question per line>" + skip + "\n\n"
                + "Line formats (use | only as a separator, never inside text):\n"
                + "MCQ|question|option A|option B|option C|option D|correct letter A-D\n"
                + "TF|statement|TRUE or FALSE\n"
                + "SA|question|model answer in 1-3 sentences\n\n"
                + "Rules: put EVERY question on its OWN line. MCQ lines have exactly 7 fields, TF lines exactly 3, SA lines exactly 3.\n"
                + "A TF line ends with ONE word, TRUE or FALSE. Make sure every answer key is correct.\n"
                + "A long answer stays on ONE line (no line breaks inside a question).\n"
                + "Example lines (they only show the format; never use these questions, take every question from the notes):\n"
                + "MCQ|Which keyword creates an object?|new|class|void|this|A\n"
                + "TF|Java array indexes start at 1.|FALSE\n"
                + "SA|Why is a base case needed in recursion?|It stops the recursive calls; without it the method never ends.";
    }

    /**
     * {MCQ, TF, SA} question counts for n questions from percentages that add up to 100.
     * Each type gets its whole share; the 1-2 left over go to the biggest fractions (a 0% type never gets one).
     */
    public static int[] questionMix(int n, int[] pct) {
        int[] out = new int[3];
        int[] fraction = new int[3];
        int left = n;
        for (int t = 0; t < 3; t++) {
            out[t] = n * pct[t] / 100;
            fraction[t] = pct[t] == 0 ? -1 : n * pct[t] % 100;
            left -= out[t];
        }
        for (; left > 0; left--) {
            int best = 0;
            for (int t = 1; t < 3; t++) if (fraction[t] > fraction[best]) best = t;
            out[best]++;
            fraction[best] = -1;
        }
        return out;
    }

    // ---------- call 2: marking ----------

    private static final String MARKING_PROMPT =
            "You are a fair examiner. Mark each student answer. For each question output one line:\n"
            + "<question number>|<marks awarded>|<feedback: why it is wrong, or how it could be better; \"Correct.\" if perfect>\n"
            + "Then a line " + AIResponseParser.SUMMARY + " followed by 2-3 sentences on the student's weak topics and what to revise.\n"
            + "Output nothing else.";

    public String markAttempt(StudySet set, Quiz answered) throws AIServiceException {
        StringBuilder msg = new StringBuilder("Revision notes:\n").append(set.getNotes()).append("\n\nAnswers to mark:\n");
        for (int i = 0; i < answered.getCount(); i++) {
            Question q = answered.get(i);
            msg.append("Q").append(q.getNumber()).append(" [").append(q.getType()).append(", max ")
               .append(q.getMaxMarks()).append(" marks]: ").append(q.getText()).append('\n')
               .append("Correct/model answer: ").append(q.correctAnswerText()).append('\n')
               .append("Student answer: ").append(q.describeAnswer(q.getStudentAnswer())).append("\n\n");
        }
        try {
            return send(config.get("TEXT_MODEL", "ilmu-mini-v3.3"), MARKING_PROMPT, jsonString(msg.toString()), 0.3);
        } catch (NotesTooLongException e) {
            throw new AIServiceException(e.getMessage());
        }
    }

    // ---------- HTTP ----------

    /** userContentJson is already JSON: a quoted string or a content-parts array. */
    private String send(String model, String systemPrompt, String userContentJson, double temperature)
            throws AIServiceException, NotesTooLongException {
        String key = config.get("API_KEY", "");
        if (key.isEmpty() || key.startsWith("PUT_")) {
            throw new AIServiceException("No AI API key. Put API_KEY=your-key in config.txt next to the app.");
        }
        String body = "{\"model\":" + jsonString(model) + ",\"temperature\":" + temperature + ",\"messages\":["
                + "{\"role\":\"system\",\"content\":" + jsonString(systemPrompt) + "},"
                + "{\"role\":\"user\",\"content\":" + userContentJson + "}]}";
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(config.get("API_URL", DEFAULT_URL)))
                    .timeout(TIMEOUT)
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
        } catch (IllegalArgumentException e) {
            throw new AIServiceException("API_URL in config.txt is not a valid address.");
        }
        HttpResponse<String> res;
        try {
            res = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException e) {
            throw new AIServiceException("The AI took too long to answer. Try fewer pages or try again.");
        } catch (IOException e) {
            throw new AIServiceException("Cannot reach the AI service. Check your internet connection.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AIServiceException("The AI request was interrupted.");
        }
        checkStatus(res.statusCode(), res.body());
        return extractContent(res.body());
    }

    private static void checkStatus(int code, String body) throws AIServiceException, NotesTooLongException {
        if (code == 200) return;
        String detail = body == null ? "" : body.substring(0, Math.min(200, body.length()));
        switch (code) {
            case 401: throw new AIServiceException("The AI API key was rejected. Check API_KEY in config.txt.");
            case 402: throw new AIServiceException("The AI account has no credit left.");
            case 413: throw new NotesTooLongException("The PDF files are too large for the AI (about 30 pages in total). Upload fewer pages at a time.");
            case 429: throw new AIServiceException("Too many AI requests or quota used up. Wait a minute and try again.");
            case 503: throw new AIServiceException("The AI took too long to answer. Try fewer pages or try again.");
            default: throw new AIServiceException("The AI service returned error " + code + ": " + detail);
        }
    }

    /**
     * Reads choices[0].message.content out of the response JSON.
     * shortcut: not a full JSON parser, only finds the first "content" after "choices"; fine for this API's replies.
     */
    public static String extractContent(String body) throws AIServiceException {
        int c = body.indexOf("\"choices\"");
        int k = c < 0 ? -1 : body.indexOf("\"content\"", c);
        if (k < 0) throw new AIServiceException("Unexpected reply from the AI service.");
        int i = k + "\"content\"".length();
        while (i < body.length() && (Character.isWhitespace(body.charAt(i)) || body.charAt(i) == ':')) i++;
        if (i >= body.length() || body.charAt(i) != '"') throw new AIServiceException("The AI returned an empty answer.");
        StringBuilder sb = new StringBuilder();
        for (i++; i < body.length(); i++) {
            char ch = body.charAt(i);
            if (ch == '"') return sb.toString();
            if (ch != '\\' || i + 1 >= body.length()) {
                sb.append(ch);
                continue;
            }
            char e = body.charAt(++i);
            switch (e) {
                case 'n': sb.append('\n'); break;
                case 't': sb.append('\t'); break;
                case 'r': sb.append('\r'); break;
                case 'b': sb.append('\b'); break;
                case 'f': sb.append('\f'); break;
                case 'u':
                    if (i + 4 >= body.length()) throw new AIServiceException("Reply from the AI service was cut off.");
                    sb.append((char) Integer.parseInt(body.substring(i + 1, i + 5), 16));
                    i += 4;
                    break;
                default: sb.append(e); // \" \\ \/
            }
        }
        throw new AIServiceException("Reply from the AI service was cut off.");
    }

    static String jsonString(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (ch < 0x20) sb.append(String.format("\\u%04x", (int) ch));
                    else sb.append(ch);
            }
        }
        return sb.append('"').toString();
    }
}
