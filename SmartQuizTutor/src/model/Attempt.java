package model;

import exception.DataFileException;
import service.FileManager;

/**
 * One try at a quiz: the student's answers, marks and feedback.
 * attempts.txt line: attemptId|quizId|username|date|status|score|total|summary
 * answers.txt line:  attemptId|no|studentAnswer|marks|feedback
 */
public class Attempt {
    public static final String MARKED = "MARKED";
    public static final String PENDING = "PENDING";

    private final String attemptId, quizId, username, date;
    private String status;
    private int score;
    private final int total;
    private String summary;

    private final String[] answers = new String[Quiz.MAX_QUESTIONS];
    private final int[] marks = new int[Quiz.MAX_QUESTIONS];
    private final String[] feedback = new String[Quiz.MAX_QUESTIONS];
    private int questionCount = 0;

    public Attempt(String attemptId, String quizId, String username, String date,
                   String status, int score, int total, String summary) {
        this.attemptId = attemptId;
        this.quizId = quizId;
        this.username = username;
        this.date = date;
        this.status = status;
        this.score = score;
        this.total = total;
        this.summary = summary;
    }

    public static Attempt fromQuiz(String attemptId, String quizId, String username, String date,
                                   Quiz quiz, String summary) {
        Attempt a = new Attempt(attemptId, quizId, username, date, PENDING, 0, quiz.getTotalMarks(), summary);
        a.updateFrom(quiz, summary);
        return a;
    }

    /** Copies answers, marks and feedback out of a marked quiz. */
    public void updateFrom(Quiz quiz, String summary) {
        for (int i = 0; i < quiz.getCount(); i++) {
            Question q = quiz.get(i);
            setAnswer(i + 1, q.getStudentAnswer(), q.getAwardedMarks(), q.getFeedback());
        }
        this.score = quiz.getScore();
        this.status = quiz.isFullyMarked() ? MARKED : PENDING;
        this.summary = summary;
    }

    /** Puts this attempt's answers, marks and feedback onto a blank copy of the quiz (for display or re-marking). */
    public void applyTo(Quiz blank) {
        for (int i = 0; i < blank.getCount() && i < questionCount; i++) {
            Question q = blank.get(i);
            q.setStudentAnswer(answers[i]);
            q.setResult(marks[i], feedback[i]);
        }
    }

    public void setAnswer(int number, String answer, int mark, String fb) {
        if (number < 1 || number > Quiz.MAX_QUESTIONS) throw new IllegalArgumentException("Bad question number " + number);
        answers[number - 1] = answer;
        marks[number - 1] = mark;
        feedback[number - 1] = fb;
        if (number > questionCount) questionCount = number;
    }

    public String getAttemptId() { return attemptId; }
    public String getQuizId() { return quizId; }
    public String getUsername() { return username; }
    public String getDate() { return date; }
    public String getStatus() { return status; }
    public int getScore() { return score; }
    public int getTotal() { return total; }
    public String getSummary() { return summary; }
    public boolean isPending() { return PENDING.equals(status); }

    public String toFileLine() {
        return FileManager.join(attemptId, quizId, username, date, status,
                String.valueOf(score), String.valueOf(total), summary);
    }

    /** One answers.txt line per question. */
    public String[] answerLines() {
        String[] lines = new String[questionCount];
        for (int i = 0; i < questionCount; i++) {
            lines[i] = FileManager.join(attemptId, String.valueOf(i + 1), answers[i], String.valueOf(marks[i]), feedback[i]);
        }
        return lines;
    }

    public static Attempt fromLine(String line) throws DataFileException {
        String[] f = FileManager.split(line);
        if (f.length != 8) throw new DataFileException("Corrupt line in attempts.txt: " + line);
        try {
            return new Attempt(f[0], f[1], f[2], f[3], f[4], Integer.parseInt(f[5]), Integer.parseInt(f[6]), f[7]);
        } catch (NumberFormatException e) {
            throw new DataFileException("Corrupt score in attempts.txt: " + line);
        }
    }
}
