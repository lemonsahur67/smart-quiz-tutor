package exception;

/** Thrown when the student submits a quiz with blank answers. */
public class UnansweredQuestionException extends QuizAppException {
    public UnansweredQuestionException(int blankCount) {
        super(blankCount + " question(s) are still unanswered. Please answer every question before submitting.");
    }
}
