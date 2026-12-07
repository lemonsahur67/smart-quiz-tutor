package model;

import exception.DataFileException;
import service.FileManager;

/**
 * Notes + quiz generated from one upload.
 * studysets.txt line: setId|owner|title|sourceType|sourceFile|focus|difficulty|createdAt
 */
public class StudySet {
    /** Owner value for the sample sets every user can see. */
    public static final String SAMPLE_OWNER = "*";

    private final String setId, owner, title, sourceType, sourceFile, focus, difficulty, createdAt;
    private String notes = "";
    private Quiz quiz = new Quiz();

    public StudySet(String setId, String owner, String title, String sourceType, String sourceFile,
                    String focus, String difficulty, String createdAt) {
        this.setId = setId;
        this.owner = owner;
        this.title = title;
        this.sourceType = sourceType;
        this.sourceFile = sourceFile;
        this.focus = focus;
        this.difficulty = difficulty;
        this.createdAt = createdAt;
    }

    public String getSetId() { return setId; }
    public String getOwner() { return owner; }
    public String getTitle() { return title; }
    public String getSourceType() { return sourceType; }
    public String getSourceFile() { return sourceFile; }
    public String getFocus() { return focus; }
    public String getDifficulty() { return difficulty; }
    public String getCreatedAt() { return createdAt; }
    public String getNotes() { return notes; }
    public Quiz getQuiz() { return quiz; }
    public void setNotes(String notes) { this.notes = notes; }
    public void setQuiz(Quiz quiz) { this.quiz = quiz; }

    public boolean isSample() { return SAMPLE_OWNER.equals(owner); }

    public boolean isVisibleTo(String username) {
        return isSample() || owner.equals(username);
    }

    public String toFileLine() {
        return FileManager.join(setId, owner, title, sourceType, sourceFile, focus, difficulty, createdAt);
    }

    public static StudySet fromLine(String line) throws DataFileException {
        String[] f = FileManager.split(line);
        if (f.length != 8) throw new DataFileException("Corrupt line in studysets.txt: " + line);
        return new StudySet(f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7]);
    }

    /** Text shown in the Home list. */
    @Override
    public String toString() {
        return (isSample() ? "[Sample] " : "") + title + "  —  " + quiz.getCount() + " questions, "
                + difficulty.toLowerCase() + "  (" + createdAt.replace('T', ' ') + ")";
    }
}
