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

    // ---------- call 1: notes + quiz ----------

    /** Pass either notesText or pdfBytes (the other null). Returns the raw AI reply for AIResponseParser. */
    public String generateStudySet(String notesText, byte[] pdfBytes, int questionCount, String difficulty, String focus)
            throws AIServiceException, NotesTooLongException {
        String system = studySetPrompt(questionCount, difficulty, focus);
        String userContent;
        String model;
        if (pdfBytes != null) {
            model = config.get("VISION_MODEL", "ilmu-vision-v1.3");
            String dataUri = "data:application/pdf;base64," + Base64.getEncoder().encodeToString(pdfBytes);
            userContent = "[{\"type\":\"text\",\"text\":\"Lecture notes attached.\"},"
                    + "{\"type\":\"image_url\",\"image_url\":{\"url\":" + jsonString(dataUri) + "}}]";
        } else {
            model = config.get("TEXT_MODEL", "ilmu-mini-v3.3");
            userContent = jsonString(notesText);
        }
        return send(model, system, userContent);
    }

    static String studySetPrompt(int n, String difficulty, String focus) {
        int[] mix = questionMix(n);
        String focusPart = focus == null || focus.isBlank() ? "" : " (focus only on: " + focus.trim() + ")";
        return "You are a university study tutor. Using ONLY the lecture notes provided" + focusPart + ",\n"
                + "write a revision summary and a quiz at " + difficulty.toLowerCase() + " difficulty.\n\n"
                + "Reply in EXACTLY this format, nothing else:\n"
                + AIResponseParser.NOTES + "\n"
                + "<one-page summary, bullet points starting with \"- \", grouped under \"## Topic\" headings>\n"
                + AIResponseParser.QUIZ + "\n"
                + "<exactly " + n + " lines: " + mix[0] + " MCQ, " + mix[1] + " TF, " + mix[2] + " SA lines, one question per line>\n\n"
                + "Line formats (use | only as a separator, never inside text):\n"
                + "MCQ|question|option A|option B|option C|option D|correct letter A-D\n"
                + "TF|statement|TRUE or FALSE\n"
                + "SA|question|model answer in 1-3 sentences\n\n"
                + "Rules: put EVERY question on its OWN line. MCQ lines have exactly 7 fields, TF lines exactly 3, SA lines exactly 3.\n"
                + "A TF line ends with ONE word, TRUE or FALSE. Make sure every answer key is correct.\n"
                + "Example lines:\n"
                + "MCQ|Which keyword creates an object?|new|class|void|this|A\n"
                + "TF|Java array indexes start at 1.|FALSE\n"
                + "SA|Why is a base case needed in recursion?|It stops the recursive calls; without it the method never ends.";
    }

    /** {MCQ, TF, SA} counts: about 50% / 20% / 30%. */
    public static int[] questionMix(int n) {
        int mcq = Math.round(n * 0.5f);
        int tf = Math.round(n * 0.2f);
        return new int[] {mcq, tf, n - mcq - tf};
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
            return send(config.get("TEXT_MODEL", "ilmu-mini-v3.3"), MARKING_PROMPT, jsonString(msg.toString()));
        } catch (NotesTooLongException e) {
            throw new AIServiceException(e.getMessage());
        }
    }

    // ---------- HTTP ----------

    /** userContentJson is already JSON: a quoted string or a content-parts array. */
    private String send(String model, String systemPrompt, String userContentJson)
            throws AIServiceException, NotesTooLongException {
        String key = config.get("API_KEY", "");
        if (key.isEmpty() || key.startsWith("PUT_")) {
            throw new AIServiceException("No AI API key. Put API_KEY=your-key in config.txt next to the app.");
        }
        String body = "{\"model\":" + jsonString(model) + ",\"temperature\":0.3,\"messages\":["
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
            case 413: throw new NotesTooLongException("The PDF is too large for the AI (max 30 pages). Upload one chapter at a time.");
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
