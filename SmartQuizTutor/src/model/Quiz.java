package model;

import exception.DataFileException;
import service.FileManager;

/**
 * One quiz made from a study set's notes, with its own settings; the questions sit in a plain array with a counter.
 * quizzes.txt line: quizId|setId|difficulty|mix|createdAt   (mix = MCQ/TF/SA percentages, e.g. 50/20/30)
 */
public class Quiz {
    public static final int MAX_QUESTIONS = 15;
    /** MCQ / True-False / Short-answer percentages used when the student does not choose. */
    public static final int[] DEFAULT_MIX = {50, 20, 30};

    private final Question[] questions;
    private int count = 0;
    private String quizId = "", setId = "", difficulty = "MEDIUM", createdAt = "";
    private int[] mix = DEFAULT_MIX;

    public Quiz() {
        this(MAX_QUESTIONS);
    }

    /** A bigger capacity is only used while parsing, when the AI is asked for a few spare questions. */
    public Quiz(int capacity) {
        questions = new Question[capacity];
    }

    /** Adds at the end and numbers the question by its position (1, 2, 3...). */
    public void add(Question q) {
        if (isFull()) throw new IllegalStateException("A quiz holds at most " + questions.length + " questions");
        q.number = count + 1;
        questions[count++] = q;
    }

    public boolean isFull() { return count == questions.length; }

    public int getCount() { return count; }

    public Question get(int index) {
        if (index < 0 || index >= count) throw new IndexOutOfBoundsException("No question " + index);
        return questions[index];
    }

    public int getTotalMarks() {
        int total = 0;
        for (int i = 0; i < count; i++) total += questions[i].getMaxMarks();
        return total;
    }

    /** Sum of marks for questions that have been marked so far. */
    public int getScore() {
        int score = 0;
        for (int i = 0; i < count; i++) if (questions[i].isMarked()) score += questions[i].getAwardedMarks();
        return score;
    }

    public boolean isFullyMarked() {
        for (int i = 0; i < count; i++) if (!questions[i].isMarked()) return false;
        return true;
    }

    public int countUnanswered() {
        int blank = 0;
        for (int i = 0; i < count; i++) if (!questions[i].isAnswered()) blank++;
        return blank;
    }

    /** A fresh answer sheet: same questions and settings, no answers or marks. */
    public Quiz copyBlank() {
        Quiz copy = new Quiz();
        for (int i = 0; i < count; i++) copy.add(questions[i].copyBlank());
        copy.setInfo(quizId, setId, difficulty, mix, createdAt);
        return copy;
    }

    public void setInfo(String quizId, String setId, String difficulty, int[] mix, String createdAt) {
        this.quizId = quizId;
        this.setId = setId;
        this.difficulty = difficulty;
        this.mix = new int[] {mix[0], mix[1], mix[2]};
        this.createdAt = createdAt;
    }

    public String getQuizId() { return quizId; }
    public String getSetId() { return setId; }
    public String getDifficulty() { return difficulty; }
    public int[] getMix() { return new int[] {mix[0], mix[1], mix[2]}; }
    public String getCreatedAt() { return createdAt; }

    public String toFileLine() {
        return FileManager.join(quizId, setId, difficulty, mix[0] + "/" + mix[1] + "/" + mix[2], createdAt);
    }

    public static Quiz fromLine(String line) throws DataFileException {
        String[] f = FileManager.split(line);
        if (f.length != 5) throw new DataFileException("Corrupt line in quizzes.txt: " + line);
        Quiz q = new Quiz();
        q.setInfo(f[0], f[1], f[2], parseMix(f[3], line), f[4]);
        return q;
    }

    /** "50/20/30" -> {50, 20, 30}. */
    public static int[] parseMix(String text, String line) throws DataFileException {
        String[] p = text.split("/");
        try {
            return new int[] {Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])};
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            throw new DataFileException("Corrupt question mix: " + line);
        }
    }

    /** Text shown in the quiz list on the notes screen. */
    @Override
    public String toString() {
        String when = createdAt.length() >= 16 ? createdAt.substring(5, 16).replace('T', ' ') : createdAt;
        return count + " questions, " + difficulty.toLowerCase() + ", " + mix[0] + "/" + mix[1] + "/" + mix[2] + "  (" + when + ")";
    }
}
