package model;

/** Multiple choice with options A-D. Answer is stored as the letter. */
public class MCQQuestion extends Question {
    private final String[] options = new String[4];
    private final char correct;

    public MCQQuestion(int number, String text, String[] options, String correctLetter) {
        super(number, text);
        if (options.length != 4) throw new IllegalArgumentException("MCQ needs 4 options");
        for (int i = 0; i < 4; i++) {
            if (options[i] == null || options[i].isBlank()) throw new IllegalArgumentException("Empty MCQ option");
            this.options[i] = options[i].trim();
        }
        String c = correctLetter == null ? "" : correctLetter.trim().toUpperCase();
        // Accept "B" or "B) ..." but not a word like "Base".
        boolean ok = !c.isEmpty() && c.charAt(0) >= 'A' && c.charAt(0) <= 'D'
                && (c.length() == 1 || !Character.isLetter(c.charAt(1)));
        if (!ok) throw new IllegalArgumentException("MCQ answer must be A-D");
        this.correct = c.charAt(0);
    }

    public String[] getOptions() { return options.clone(); }

    @Override public String getType() { return "MCQ"; }
    @Override public int getMaxMarks() { return 1; }
    @Override public boolean canAutoMark() { return true; }

    @Override
    public int autoMark() {
        return studentAnswer.equalsIgnoreCase(String.valueOf(correct)) ? 1 : 0;
    }

    @Override
    public String correctAnswerText() {
        return describeAnswer(String.valueOf(correct));
    }

    @Override
    public String describeAnswer(String answer) {
        if (answer.length() == 1) {
            int i = Character.toUpperCase(answer.charAt(0)) - 'A';
            if (i >= 0 && i < 4) return Character.toUpperCase(answer.charAt(0)) + ") " + options[i];
        }
        return answer;
    }

    @Override
    protected String[] answerFields() {
        return new String[] {options[0], options[1], options[2], options[3], String.valueOf(correct)};
    }

    @Override
    public Question copyBlank() {
        return new MCQQuestion(number, text, options, String.valueOf(correct));
    }
}
