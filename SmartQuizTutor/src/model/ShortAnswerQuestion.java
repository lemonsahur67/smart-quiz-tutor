package model;

/** Free-text answer. Only the AI can mark it, against the model answer. */
public class ShortAnswerQuestion extends Question {
    private final String modelAnswer;

    public ShortAnswerQuestion(int number, String text, String modelAnswer) {
        super(number, text);
        if (modelAnswer == null || modelAnswer.isBlank()) throw new IllegalArgumentException("SA needs a model answer");
        this.modelAnswer = modelAnswer.trim();
    }

    @Override public String getType() { return "SA"; }
    @Override public int getMaxMarks() { return 3; }
    @Override public boolean canAutoMark() { return false; }

    @Override
    public int autoMark() {
        throw new IllegalStateException("Short answers can only be marked by the AI");
    }

    @Override
    public String correctAnswerText() {
        return modelAnswer;
    }

    @Override
    protected String[] answerFields() {
        return new String[] {modelAnswer};
    }

    @Override
    public Question copyBlank() {
        return new ShortAnswerQuestion(number, text, modelAnswer);
    }
}
