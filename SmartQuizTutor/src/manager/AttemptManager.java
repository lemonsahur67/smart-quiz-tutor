package manager;

import exception.AIServiceException;
import exception.DataFileException;
import exception.InvalidAIResponseException;
import exception.UnansweredQuestionException;
import java.io.IOException;
import java.time.LocalDateTime;
import model.Attempt;
import model.Question;
import model.Quiz;
import model.StudySet;
import service.AIResponseParser;
import service.AIService;
import service.FileManager;

/** Submits quizzes for marking and keeps every attempt (attempts.txt + answers.txt). */
public class AttemptManager {
    private static final String ATTEMPTS_FILE = "attempts.txt";
    private static final String ANSWERS_FILE = "answers.txt";

    private final AIService ai;
    private Attempt[] attempts = new Attempt[20];
    private int count = 0;

    public AttemptManager(AIService ai) {
        this.ai = ai;
    }

    public void load() throws DataFileException {
        count = 0;
        try {
            for (String line : FileManager.readLines(FileManager.file(ATTEMPTS_FILE))) {
                try {
                    add(Attempt.fromLine(line));
                } catch (DataFileException e) {
                    System.err.println(e.getMessage());
                }
            }
            for (String line : FileManager.readLines(FileManager.file(ANSWERS_FILE))) {
                String[] f = FileManager.split(line);
                Attempt a = f.length == 5 ? findById(f[0]) : null;
                try {
                    if (a == null) throw new IllegalArgumentException("unknown attempt");
                    a.setAnswer(Integer.parseInt(f[1]), f[2], Integer.parseInt(f[3]), f[4]);
                } catch (IllegalArgumentException e) { // includes NumberFormatException
                    System.err.println("Skipped corrupt line in " + ANSWERS_FILE + ": " + line);
                }
            }
        } catch (IOException e) {
            throw new DataFileException("Could not read attempts: " + e.getMessage());
        }
    }

    /**
     * Rule R7: every question must be answered. The AI marks everything; if it fails,
     * Java marks MCQ/TF and leaves short answers PENDING (rule R8 / SPEC 4.5).
     */
    public Attempt submit(String username, StudySet set, Quiz answered)
            throws UnansweredQuestionException, DataFileException {
        int blank = answered.countUnanswered();
        if (blank > 0) throw new UnansweredQuestionException(blank);

        String summary;
        try {
            summary = markWithRetry(set, answered);
        } catch (AIServiceException | InvalidAIResponseException e) {
            summary = fallbackMark(answered, e.getMessage());
        }
        Attempt a = Attempt.fromQuiz(nextId(), answered.getQuizId(), username,
                LocalDateTime.now().withNano(0).toString(), answered, summary);
        add(a);
        save();
        return a;
    }

    /** "Mark now" for a PENDING attempt once the AI is reachable again. */
    public void markPending(Attempt attempt, StudySet set, Quiz original)
            throws AIServiceException, InvalidAIResponseException, DataFileException {
        Quiz quiz = original.copyBlank();
        attempt.applyTo(quiz);
        String summary = markWithRetry(set, quiz);
        attempt.updateFrom(quiz, summary);
        save();
    }

    /** The AI occasionally breaks the reply format; one more try usually fixes it (marking takes ~1 s). */
    private String markWithRetry(StudySet set, Quiz quiz) throws AIServiceException, InvalidAIResponseException {
        try {
            return AIResponseParser.applyMarking(ai.markAttempt(set, quiz), quiz);
        } catch (InvalidAIResponseException firstTry) {
            return AIResponseParser.applyMarking(ai.markAttempt(set, quiz), quiz);
        }
    }

    private static String fallbackMark(Quiz quiz, String reason) {
        for (int i = 0; i < quiz.getCount(); i++) {
            Question q = quiz.get(i);
            if (q.canAutoMark()) {
                int mark = q.autoMark();
                q.setResult(mark, mark == q.getMaxMarks() ? "Correct." : "Correct answer: " + q.correctAnswerText());
            } else {
                q.setResult(Question.NOT_MARKED, "Pending AI marking.");
            }
        }
        return "AI marking unavailable: " + reason
                + " Multiple-choice and True/False were marked by the app. Press \"Mark now\" later for the short answers.";
    }

    /** The user's attempts, newest first. */
    public Attempt[] listFor(String username) {
        int n = 0;
        for (int i = 0; i < count; i++) if (attempts[i].getUsername().equals(username)) n++;
        Attempt[] out = new Attempt[n];
        int k = 0;
        for (int i = count - 1; i >= 0; i--) if (attempts[i].getUsername().equals(username)) out[k++] = attempts[i];
        return out;
    }

    public int getCount() { return count; }

    /** Removes every attempt at any quiz of a deleted study set. Returns how many were removed. */
    public int deleteForSet(StudySet set) throws DataFileException {
        int kept = 0;
        for (int i = 0; i < count; i++) if (set.findQuiz(attempts[i].getQuizId()) == null) attempts[kept++] = attempts[i];
        int removed = count - kept;
        for (int i = kept; i < count; i++) attempts[i] = null;
        count = kept;
        if (removed > 0) save();
        return removed;
    }

    private Attempt findById(String id) {
        for (int i = 0; i < count; i++) if (attempts[i].getAttemptId().equals(id)) return attempts[i];
        return null;
    }

    private void add(Attempt a) {
        if (count == attempts.length) {
            Attempt[] bigger = new Attempt[attempts.length * 2];
            for (int i = 0; i < count; i++) bigger[i] = attempts[i];
            attempts = bigger;
        }
        attempts[count++] = a;
    }

    private void save() throws DataFileException {
        String[] lines = new String[count];
        int answerTotal = 0;
        for (int i = 0; i < count; i++) {
            lines[i] = attempts[i].toFileLine();
            answerTotal += attempts[i].answerLines().length;
        }
        String[] answerLines = new String[answerTotal];
        int n = 0;
        for (int i = 0; i < count; i++) for (String l : attempts[i].answerLines()) answerLines[n++] = l;
        try {
            FileManager.writeLines(FileManager.file(ATTEMPTS_FILE), lines, count);
            FileManager.writeLines(FileManager.file(ANSWERS_FILE), answerLines, n);
        } catch (IOException e) {
            throw new DataFileException("Could not save attempts: " + e.getMessage());
        }
    }

    private String nextId() {
        int max = 0;
        for (int i = 0; i < count; i++) {
            try {
                max = Math.max(max, Integer.parseInt(attempts[i].getAttemptId().substring(1)));
            } catch (NumberFormatException | IndexOutOfBoundsException ignored) {
                // non-standard id: ignore when numbering
            }
        }
        return String.format("A%04d", max + 1);
    }
}
