package service;

import exception.InvalidAIResponseException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import model.Question;
import model.Quiz;

/** Turns the AI's plain-text replies into notes, questions and marks, rejecting anything off-format. */
public final class AIResponseParser {
    public static final String NOTES = "===NOTES===";
    public static final String QUIZ = "===QUIZ===";
    public static final String SUMMARY = "===SUMMARY===";
    public static final int MIN_QUESTIONS = 3;

    private static final Pattern MARK_LINE = Pattern.compile("^\\s*Q?(\\d+)\\s*\\|\\s*(-?\\d+)\\s*\\|(.*)$");

    private AIResponseParser() {}

    /**
     * Finds a section marker such as ===QUIZ===, allowing spaces or line breaks inside it
     * (the AI has written "===\nSUMMARY==="). Returns {start, end} or null.
     */
    private static int[] find(String reply, String word) {
        Matcher m = Pattern.compile("={2,}\\s*" + word + "\\s*={2,}", Pattern.CASE_INSENSITIVE).matcher(reply);
        return m.find() ? new int[] {m.start(), m.end()} : null;
    }

    /** The text after ===NOTES=== (up to ===QUIZ=== if the AI added one). */
    public static String parseNotes(String reply) throws InvalidAIResponseException {
        int[] n = find(reply, "NOTES");
        if (n == null) throw new InvalidAIResponseException("The AI reply is missing the notes section. Please try again.");
        int[] q = find(reply, "QUIZ");
        int end = q != null && q[0] > n[1] ? q[0] : reply.length();
        String notes = reply.substring(n[1], end).trim().replaceAll("```\\s*$", "").trim();
        if (notes.isEmpty()) throw new InvalidAIResponseException("The AI returned empty notes. Please try again.");
        return notes;
    }

    /** Bad question lines are skipped; fewer than MIN_QUESTIONS good ones is an error. */
    public static Quiz parseQuiz(String reply) throws InvalidAIResponseException {
        return parseQuiz(reply, MIN_QUESTIONS);
    }

    /** As above with a custom minimum (a top-up call may rightly return only one or two questions). */
    public static Quiz parseQuiz(String reply, int min) throws InvalidAIResponseException {
        int[] q = find(reply, "QUIZ");
        if (q == null) throw new InvalidAIResponseException("The AI reply has no quiz section. Please try again.");
        Quiz quiz = new Quiz(Quiz.MAX_QUESTIONS + 10); // room for the spare questions the AI is asked for
        for (String raw : joinBrokenLines(reply.substring(q[1]))) {
          // The AI sometimes puts two questions on one line ("SA|q|a|SA|q2|a2"): split before each type tag.
          for (String piece : raw.split("\\|(?=\\s*(?:MCQ|TF|SA)\\s*\\|)")) {
            String t = piece.trim().replaceAll("[|\\s]+$", ""); // drop trailing empty fields
            if (t.isEmpty() || t.startsWith("```") || quiz.isFull()) continue;
            String[] parts = t.split("\\|", -1);
            for (int i = 0; i < parts.length; i++) parts[i] = parts[i].trim();
            try {
                quiz.add(Question.create(quiz.getCount() + 1, parts, 0));
            } catch (IllegalArgumentException skip) {
                // Off-format line: leave it out rather than fail the whole quiz.
            }
          }
        }
        if (quiz.getCount() < min) {
            throw new InvalidAIResponseException("The AI produced only " + quiz.getCount()
                    + " usable question(s). Please try again or give clearer notes.");
        }
        return quiz;
    }

    /**
     * The AI sometimes breaks a long answer over two lines; a plain-text line (no "|" at all) is glued back
     * onto the SA line before it.
     */
    private static String[] joinBrokenLines(String text) {
        String[] lines = text.split("\n");
        String[] out = new String[lines.length];
        int n = 0;
        for (String line : lines) {
            String t = line.trim();
            // only SA answers are free text; glued onto MCQ/TF it would spoil the answer letter
            boolean continuation = n > 0 && out[n - 1].trim().toUpperCase().startsWith("SA") && !t.isEmpty() && !t.contains("|")
                    && !t.startsWith("```") && !t.startsWith("=");
            if (continuation) out[n - 1] += " " + t;
            else out[n++] = line;
        }
        String[] exact = new String[n];
        for (int i = 0; i < n; i++) exact[i] = out[i];
        return exact;
    }

    /**
     * Reads "number|marks|feedback" lines plus a summary and writes them onto the quiz.
     * Everything is checked first; the quiz is changed only if the whole reply is valid.
     * Returns the summary text.
     */
    public static String applyMarking(String reply, Quiz quiz) throws InvalidAIResponseException {
        int[] sm = find(reply, "SUMMARY");
        if (sm == null) throw new InvalidAIResponseException("The AI marking has no summary section.");
        int s = sm[0];
        String summary = reply.substring(sm[1]).trim();
        if (summary.isEmpty()) throw new InvalidAIResponseException("The AI marking summary is empty.");

        int count = quiz.getCount();
        int[] marks = new int[count];
        String[] feedback = new String[count];
        for (int i = 0; i < count; i++) marks[i] = Question.NOT_MARKED;

        for (String line : reply.substring(0, s).split("\n")) {
            Matcher m = MARK_LINE.matcher(line);
            if (!m.matches()) continue;
            int no = Integer.parseInt(m.group(1));
            int mark = Integer.parseInt(m.group(2));
            if (no < 1 || no > count) throw new InvalidAIResponseException("The AI marked a question that does not exist (Q" + no + ").");
            if (marks[no - 1] != Question.NOT_MARKED) throw new InvalidAIResponseException("The AI marked Q" + no + " twice.");
            int max = quiz.get(no - 1).getMaxMarks(); // the limit comes from Java, never from the AI
            if (mark < 0 || mark > max) throw new InvalidAIResponseException("The AI gave Q" + no + " " + mark + " marks (allowed 0-" + max + ").");
            marks[no - 1] = mark;
            feedback[no - 1] = m.group(3).trim();
        }
        for (int i = 0; i < count; i++) {
            if (marks[i] == Question.NOT_MARKED) throw new InvalidAIResponseException("The AI did not mark Q" + (i + 1) + ".");
        }
        for (int i = 0; i < count; i++) quiz.get(i).setResult(marks[i], feedback[i]);
        return summary;
    }
}
