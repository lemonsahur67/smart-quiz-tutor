package model;

import service.FileManager;

/**
 * One quiz question. Subclasses decide how the answer is stored, shown and marked.
 * Text layout shared by AI replies and questions.txt: TYPE|text|type-specific fields...
 */
public abstract class Question {
    public static final int NOT_MARKED = -1;

    protected int number; // set by Quiz.add from the question's position
    protected final String text;
    protected String studentAnswer = "";
    protected int awardedMarks = NOT_MARKED;
    protected String feedback = "";

    protected Question(int number, String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("Question text is empty");
        this.number = number;
        this.text = text.trim();
    }

    public int getNumber() { return number; }
    public String getText() { return text; }
    public String getStudentAnswer() { return studentAnswer; }
    public int getAwardedMarks() { return awardedMarks; }
    public String getFeedback() { return feedback; }

    public void setStudentAnswer(String answer) {
        studentAnswer = answer == null ? "" : answer.trim();
    }

    public void setResult(int marks, String feedback) {
        this.awardedMarks = marks;
        this.feedback = feedback == null ? "" : feedback.trim();
    }

    public boolean isAnswered() { return !studentAnswer.isEmpty(); }
    public boolean isMarked() { return awardedMarks != NOT_MARKED; }

    /** "MCQ", "TF" or "SA". */
    public abstract String getType();
    public abstract int getMaxMarks();
    /** True when Java can mark this question without the AI (used when the AI is down). */
    public abstract boolean canAutoMark();
    /** Java fallback marking; only called when canAutoMark() is true. */
    public abstract int autoMark();
    public abstract String correctAnswerText();
    /** The type-specific fields that follow TYPE|text in the file/AI line. */
    protected abstract String[] answerFields();
    /** Same question with no answer or marks, for "Retry same quiz". */
    public abstract Question copyBlank();

    /** How a stored answer is shown to the student; MCQ overrides this to add the option text. */
    public String describeAnswer(String answer) {
        return answer;
    }

    /** questions.txt line: setId|no|TYPE|text|fields... */
    public String toFileLine(String setId) {
        String[] extra = answerFields();
        String[] all = new String[4 + extra.length];
        all[0] = setId;
        all[1] = String.valueOf(number);
        all[2] = getType();
        all[3] = text;
        for (int i = 0; i < extra.length; i++) all[4 + i] = extra[i];
        return FileManager.join(all);
    }

    /**
     * Builds a question from fields p[start..] laid out as TYPE|text|fields...
     * Throws IllegalArgumentException on a bad layout; callers turn that into their own exception.
     */
    public static Question create(int number, String[] p, int start) {
        int n = p.length - start;
        if (n < 3) throw new IllegalArgumentException("Too few fields");
        // Strip leading numbering such as "1. MCQ" that the AI sometimes adds.
        String type = p[start].trim().replaceAll("^[^A-Za-z]*", "").toUpperCase();
        switch (type) {
            case "MCQ":
                if (n != 7) throw new IllegalArgumentException("MCQ needs 7 fields");
                return new MCQQuestion(number, p[start + 1],
                        new String[] {p[start + 2], p[start + 3], p[start + 4], p[start + 5]}, p[start + 6]);
            case "TF":
                if (n != 3) throw new IllegalArgumentException("TF needs 3 fields");
                return new TrueFalseQuestion(number, p[start + 1], p[start + 2]);
            case "SA":
                if (n != 3) throw new IllegalArgumentException("SA needs 3 fields");
                return new ShortAnswerQuestion(number, p[start + 1], p[start + 2]);
            default:
                throw new IllegalArgumentException("Unknown question type: " + type);
        }
    }
}
