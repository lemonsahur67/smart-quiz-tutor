package model;

import exception.DataFileException;
import service.FileManager;

/**
 * The notes made from one upload, plus every quiz made from them (plain array with a counter).
 * studysets.txt line: setId|owner|title|sourceType|sourceFile|focus|createdAt
 * Older lines also carried one quiz's settings (…|focus|difficulty|createdAt[|mix]); they load as
 * a set with one quiz whose quizId is the setId, so the old questions.txt and attempts.txt lines still match.
 */
public class StudySet {
    /** Owner value for the sample sets every user can see. */
    public static final String SAMPLE_OWNER = "*";

    private final String setId, owner, title, sourceType, sourceFile, focus, createdAt;
    private String notes = "";
    private Quiz[] quizzes = new Quiz[4];
    private int quizCount = 0;
    private String sourceKey; // fingerprint of the uploaded files, worked out by StudySetManager; not saved

    public StudySet(String setId, String owner, String title, String sourceType, String sourceFile,
                    String focus, String createdAt) {
        this.setId = setId;
        this.owner = owner;
        this.title = title;
        this.sourceType = sourceType;
        this.sourceFile = sourceFile;
        this.focus = focus;
        this.createdAt = createdAt;
    }

    public String getSetId() { return setId; }
    public String getOwner() { return owner; }
    public String getTitle() { return title; }
    public String getSourceType() { return sourceType; }
    public String getSourceFile() { return sourceFile; }
    public String getFocus() { return focus; }
    public String getCreatedAt() { return createdAt; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getSourceKey() { return sourceKey; }
    public void setSourceKey(String key) { sourceKey = key; }

    // ---------- quizzes ----------

    /** Adds a quiz at the end (oldest first), growing the array when full. */
    public void addQuiz(Quiz q) {
        if (quizCount == quizzes.length) {
            Quiz[] bigger = new Quiz[quizzes.length * 2];
            for (int i = 0; i < quizCount; i++) bigger[i] = quizzes[i];
            quizzes = bigger;
        }
        quizzes[quizCount++] = q;
    }

    public int getQuizCount() { return quizCount; }

    public Quiz getQuiz(int index) {
        if (index < 0 || index >= quizCount) throw new IndexOutOfBoundsException("No quiz " + index);
        return quizzes[index];
    }

    public Quiz findQuiz(String quizId) {
        for (int i = 0; i < quizCount; i++) if (quizzes[i].getQuizId().equals(quizId)) return quizzes[i];
        return null;
    }

    /** The quizzes, newest first (for the list on the notes screen). */
    public Quiz[] quizzesNewestFirst() {
        Quiz[] out = new Quiz[quizCount];
        for (int i = 0; i < quizCount; i++) out[i] = quizzes[quizCount - 1 - i];
        return out;
    }

    // ---------- ownership ----------

    public boolean isSample() { return SAMPLE_OWNER.equals(owner); }

    public boolean isVisibleTo(String username) {
        return isSample() || owner.equals(username);
    }

    // ---------- file lines ----------

    public String toFileLine() {
        return FileManager.join(setId, owner, title, sourceType, sourceFile, focus, createdAt);
    }

    public static StudySet fromLine(String line) throws DataFileException {
        String[] f = FileManager.split(line);
        if (f.length == 7) return new StudySet(f[0], f[1], f[2], f[3], f[4], f[5], f[6]);
        if (f.length != 8 && f.length != 9) throw new DataFileException("Corrupt line in studysets.txt: " + line);
        // older format: one quiz built into the set
        StudySet s = new StudySet(f[0], f[1], f[2], f[3], f[4], f[5], f[7]);
        Quiz legacy = new Quiz();
        legacy.setInfo(f[0], f[0], f[6], f.length == 9 ? Quiz.parseMix(f[8], line) : Quiz.DEFAULT_MIX, f[7]);
        s.addQuiz(legacy);
        return s;
    }

    /** Text shown in the Home list. */
    @Override
    public String toString() {
        return (isSample() ? "[Sample] " : "") + title + (focus.isEmpty() ? "" : "  [focus: " + focus + "]")
                + "  —  " + quizCount + " quiz" + (quizCount == 1 ? "" : "zes")
                + "  (" + createdAt.replace('T', ' ') + ")";
    }
}
