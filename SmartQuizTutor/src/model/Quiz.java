package model;

/** The questions of one study set, stored in a plain array with a counter. */
public class Quiz {
    public static final int MAX_QUESTIONS = 15;

    private final Question[] questions;
    private int count = 0;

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

    public Quiz copyBlank() {
        Quiz copy = new Quiz();
        for (int i = 0; i < count; i++) copy.add(questions[i].copyBlank());
        return copy;
    }
}
