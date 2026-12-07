package model;

/** True/False statement. Answer is stored as "TRUE" or "FALSE". */
public class TrueFalseQuestion extends Question {
    private final boolean correct;

    public TrueFalseQuestion(int number, String text, String correctValue) {
        super(number, text);
        String c = correctValue == null ? "" : correctValue.trim().toUpperCase();
        if (!c.equals("TRUE") && !c.equals("FALSE")) throw new IllegalArgumentException("TF answer must be TRUE or FALSE");
        this.correct = c.equals("TRUE");
    }

    @Override public String getType() { return "TF"; }
    @Override public int getMaxMarks() { return 1; }
    @Override public boolean canAutoMark() { return true; }

    @Override
    public int autoMark() {
        return studentAnswer.equalsIgnoreCase(correctAnswerText()) ? 1 : 0;
    }

    @Override
    public String correctAnswerText() {
        return correct ? "TRUE" : "FALSE";
    }

    @Override
    protected String[] answerFields() {
        return new String[] {correctAnswerText()};
    }

    @Override
    public Question copyBlank() {
        return new TrueFalseQuestion(number, text, correctAnswerText());
    }
}
