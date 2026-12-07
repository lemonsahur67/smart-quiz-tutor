import exception.AIServiceException;
import exception.DuplicateUserException;
import exception.EmptyNotesException;
import exception.InvalidAIResponseException;
import exception.InvalidInputException;
import exception.InvalidLoginException;
import exception.NotesTooLongException;
import exception.UnansweredQuestionException;
import exception.UnsupportedFileException;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import manager.AttemptManager;
import manager.StudySetManager;
import manager.UserManager;
import model.Attempt;
import model.MCQQuestion;
import model.Quiz;
import model.StudySet;
import model.TrueFalseQuestion;
import service.AIResponseParser;
import service.AIService;
import service.Config;
import service.FileManager;
import service.PasswordUtil;

/** Backend checks without JUnit or the network. Run: java -cp out SelfTest  (exit code 1 = failure) */
public class SelfTest {
    private static int passed = 0, failed = 0;

    private static final String GOOD_REPLY = "Sure! Here you go.\n"
            + "===NOTES===\n## Arrays\n- Indexes start at 0\n"
            + "===QUIZ===\n"
            + "MCQ|First index of an array?|1|0|-1|2|B\n"
            + "1. TF|Arrays grow automatically.|FALSE\n"
            + "SA|Why keep a count variable?|To know how many slots are in use.\n"
            + "MCQ|Broken line|only|three\n"
            + "MCQ|Bad letter|a|b|c|d|E\n"
            + "```\n";

    interface Body { void run() throws Exception; }

    public static void main(String[] args) throws Exception {
        // ---- shipped sample data loads (read-only) ----
        FileManager.setDataDir(Paths.get("data"));
        StudySetManager real = new StudySetManager(new AIService(new Config()));
        real.load();
        StudySet sample = real.findById("S0001");
        check(sample != null && sample.isSample(), "sample study set S0001 loads");
        check(sample != null && sample.getQuiz().getCount() == 10, "sample has 10 questions");
        check(sample != null && sample.getNotes().startsWith("## What an array is"), "sample notes load");

        // everything below writes into a temporary folder
        Path tmp = Files.createTempDirectory("smartquiz-selftest");
        FileManager.setDataDir(tmp);
        AIService noKeyAi = new AIService(new Config()); // no API key: every AI call fails fast, offline

        // 1. escaping
        String tricky = "a|b\\c\nd|";
        check(FileManager.unescape(FileManager.escape(tricky)).equals(tricky), "escape/unescape round trip");
        String[] f = FileManager.split(FileManager.join("x|y", "", "z\nw"));
        check(f.length == 3 && f[0].equals("x|y") && f[1].isEmpty() && f[2].equals("z\nw"), "join/split keeps fields");

        // 2. study-set reply parsing
        check(AIResponseParser.parseNotes(GOOD_REPLY).equals("## Arrays\n- Indexes start at 0"), "notes parsed");
        Quiz quiz = AIResponseParser.parseQuiz(GOOD_REPLY);
        check(quiz.getCount() == 3, "3 good questions kept, 2 bad lines skipped");
        check(quiz.get(0).getType().equals("MCQ") && quiz.get(1).getType().equals("TF") && quiz.get(2).getType().equals("SA"),
                "question types MCQ/TF/SA");
        check(quiz.getTotalMarks() == 5, "total marks 1+1+3");

        // real ILMU failure (8 Dec): two SA questions merged on one line + trailing "|"; broken TF line
        Quiz merged = AIResponseParser.parseQuiz("===NOTES===\nn\n===QUIZ===\n"
                + "TF|Arrays are objects.|TRUE|FALSE|F|F\n"
                + "SA|Why does index -1 fail?|It is below 0.|SA|Declare 5 ints?|int[] a = new int[5];|\n"
                + "MCQ|Default boolean?|0|false|null|x|B\n");
        check(merged.getCount() == 3 && merged.get(0).getType().equals("SA") && merged.get(1).getText().equals("Declare 5 ints?")
                && merged.get(1).correctAnswerText().equals("int[] a = new int[5];"), "merged SA lines split, broken TF skipped");

        // picking exactly n from spare questions: 7 written (4 MCQ, 1 TF, 2 SA) -> 5 kept as 3/1/1, renumbered 1..5
        Quiz spare = AIResponseParser.parseQuiz("===NOTES===\nn\n===QUIZ===\n"
                + "MCQ|m1|a|b|c|d|A\nMCQ|m2|a|b|c|d|A\nMCQ|m3|a|b|c|d|A\nMCQ|m4|a|b|c|d|A\n"
                + "TF|t1|TRUE\nSA|s1|x\nSA|s2|x\n");
        Quiz five = StudySetManager.pick(spare, 5);
        check(five.getCount() == 5 && five.get(2).getText().equals("m3") && five.get(3).getText().equals("t1")
                && five.get(4).getText().equals("s1") && five.get(4).getNumber() == 5, "pick keeps 5 with 3/1/1 mix");
        Quiz fill = StudySetManager.pick(AIResponseParser.parseQuiz("===NOTES===\nn\n===QUIZ===\n"
                + "MCQ|m1|a|b|c|d|A\nMCQ|m2|a|b|c|d|A\nMCQ|m3|a|b|c|d|A\nMCQ|m4|a|b|c|d|A\nMCQ|m5|a|b|c|d|A\n"), 5);
        check(fill.getCount() == 5, "pick fills a missing type with leftovers");

        // 3. bad replies
        expect(InvalidAIResponseException.class, "reply without quiz section", () -> AIResponseParser.parseQuiz("===NOTES===\nhi"));
        expect(InvalidAIResponseException.class, "reply without notes section", () -> AIResponseParser.parseNotes("===QUIZ===\nTF|x|TRUE"));
        expect(InvalidAIResponseException.class, "fewer than 3 questions",
                () -> AIResponseParser.parseQuiz("===NOTES===\nn\n===QUIZ===\nTF|a|TRUE\nTF|b|FALSE\n"));

        // 4. marking reply
        Quiz answered = answer(quiz.copyBlank(), "B", "TRUE", "So we know the used slots.");
        String summary = AIResponseParser.applyMarking(
                "1|1|Correct.\nQ2|0|Arrays have a fixed size.\n3|2|Also say it marks where to add next.\n===SUMMARY===\nRevise array size.", answered);
        check(answered.getScore() == 3 && answered.isFullyMarked() && summary.equals("Revise array size."), "valid marking applied");
        Quiz untouched = answer(quiz.copyBlank(), "B", "TRUE", "x");
        expect(InvalidAIResponseException.class, "mark above max rejected",
                () -> AIResponseParser.applyMarking("1|2|x\n2|0|x\n3|1|x\n===SUMMARY===\ns", untouched));
        check(!untouched.get(0).isMarked(), "rejected marking leaves quiz unchanged");
        expect(InvalidAIResponseException.class, "missing question rejected",
                () -> AIResponseParser.applyMarking("1|1|x\n2|0|x\n===SUMMARY===\ns", untouched));
        expect(InvalidAIResponseException.class, "duplicate question rejected",
                () -> AIResponseParser.applyMarking("1|1|x\n1|0|x\n2|0|x\n3|1|x\n===SUMMARY===\ns", untouched));
        expect(InvalidAIResponseException.class, "missing summary rejected",
                () -> AIResponseParser.applyMarking("1|1|x\n2|0|x\n3|1|x\n", untouched));

        // real ILMU reply (8 Dec): summary marker split over two lines, stray "===" lines
        Quiz split = answer(quiz.copyBlank(), "B", "TRUE", "x");
        String splitSummary = AIResponseParser.applyMarking("Q1|1|Correct.\n===\nQ2|0|No.\n===\nQ3|1|Vague.\n===\nSUMMARY===\nRevise.", split);
        check(splitSummary.equals("Revise.") && split.getScore() == 2, "summary marker split over lines still found");

        // 5. Java fallback marking (polymorphism)
        MCQQuestion mcq = new MCQQuestion(1, "q", new String[] {"a", "b", "c", "d"}, "B");
        mcq.setStudentAnswer("b");
        TrueFalseQuestion tf = new TrueFalseQuestion(2, "q", "FALSE");
        tf.setStudentAnswer("TRUE");
        check(mcq.autoMark() == 1 && tf.autoMark() == 0, "autoMark for MCQ and TF");
        check(mcq.correctAnswerText().equals("B) b"), "MCQ shows option text");

        // 6. passwords
        String salt = PasswordUtil.newSalt();
        check(PasswordUtil.matches("secret1", salt, PasswordUtil.hash("secret1", salt)), "same password matches");
        check(!PasswordUtil.hash("secret1", salt).equals(PasswordUtil.hash("secret1", PasswordUtil.newSalt())), "different salt, different hash");

        // 7. users: array growth, save/reload, exceptions
        UserManager users = new UserManager();
        for (int i = 1; i <= 25; i++) users.register("user" + i, "password" + i); // starts at capacity 10
        UserManager reloaded = new UserManager();
        reloaded.load();
        check(reloaded.getCount() == 25, "25 users survive array growth and reload");
        check(reloaded.login("USER7", "password7").getUsername().equals("user7"), "login is case-insensitive on username");
        expect(InvalidLoginException.class, "wrong password", () -> reloaded.login("user7", "nope123"));
        expect(DuplicateUserException.class, "duplicate username", () -> reloaded.register("user7", "whatever"));
        expect(InvalidInputException.class, "short password", () -> reloaded.register("newuser", "123"));
        expect(InvalidInputException.class, "bad username", () -> reloaded.register("a b", "password"));

        // 8. study sets: save/reload and input exceptions
        StudySetManager sets = new StudySetManager(noKeyAi);
        StudySet set = new StudySet("S0001", "user1", "Arrays", "TEXT", "S0001.txt", "", "MEDIUM", "2026-12-07T10:00");
        set.setNotes("line one\nline | two");
        set.setQuiz(AIResponseParser.parseQuiz(GOOD_REPLY));
        sets.add(set);
        sets.save(set);
        StudySetManager sets2 = new StudySetManager(noKeyAi);
        sets2.load();
        StudySet back = sets2.findById("S0001");
        check(back != null && back.getNotes().equals("line one\nline | two") && back.getQuiz().getCount() == 3,
                "study set + notes + questions reload");
        check(back != null && back.getQuiz().get(0).correctAnswerText().equals("B) 0"), "reloaded MCQ keeps answer");
        expect(EmptyNotesException.class, "empty notes", () -> sets.createFromText("user1", null, "  ", "", 5, "EASY"));
        expect(NotesTooLongException.class, "notes over 50,000 chars",
                () -> sets.createFromText("user1", null, "x".repeat(StudySetManager.MAX_TEXT_CHARS + 1), "", 5, "EASY"));
        expect(UnsupportedFileException.class, "unsupported .docx", () -> sets.createFromFile("user1", new File("notes.docx"), "", 5, "EASY"));
        expect(EmptyNotesException.class, "no file chosen", () -> sets.createFromFile("user1", null, "", 5, "EASY"));
        expect(InvalidInputException.class, "bad question count", () -> sets.createFromText("user1", null, "notes", "", 7, "EASY"));
        expect(AIServiceException.class, "no API key", () -> sets.createFromText("user1", null, "notes", "", 5, "EASY"));

        // 9. attempts: unanswered, fallback marking, save/reload
        AttemptManager attempts = new AttemptManager(noKeyAi);
        expect(UnansweredQuestionException.class, "unanswered questions", () -> attempts.submit("user1", back, back.getQuiz().copyBlank()));
        Attempt a = attempts.submit("user1", back, answer(back.getQuiz().copyBlank(), "B", "TRUE", "my answer"));
        check(a.isPending() && a.getScore() == 1 && a.getTotal() == 5, "AI down: MCQ/TF marked by Java, SA pending");
        AttemptManager attempts2 = new AttemptManager(noKeyAi);
        attempts2.load();
        Attempt a2 = attempts2.listFor("user1").length == 1 ? attempts2.listFor("user1")[0] : null;
        Quiz shown = back.getQuiz().copyBlank();
        if (a2 != null) a2.applyTo(shown);
        check(a2 != null && a2.isPending() && a2.getScore() == 1, "attempt reloads");
        check(shown.get(0).getStudentAnswer().equals("B") && shown.get(2).getFeedback().equals("Pending AI marking."),
                "answers and feedback reload");

        // 10. AI HTTP helpers
        String body = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"reasoning_content\":\"skip\","
                + "\"content\":\"Hi \\\"there\\\"\\nA\\u00e9\"}}]}";
        check(AIService.extractContent(body).equals("Hi \"there\"\nAé"), "extractContent unescapes JSON");
        int[] m5 = AIService.questionMix(5), m10 = AIService.questionMix(10), m15 = AIService.questionMix(15);
        check(m5[0] == 3 && m5[1] == 1 && m5[2] == 1 && m10[0] == 5 && m10[1] == 2 && m10[2] == 3
                && m15[0] == 8 && m15[1] == 3 && m15[2] == 4, "question mix 50/20/30");

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static Quiz answer(Quiz q, String... answers) {
        for (int i = 0; i < answers.length; i++) q.get(i).setStudentAnswer(answers[i]);
        return q;
    }

    private static void check(boolean ok, String name) {
        if (ok) passed++;
        else failed++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
    }

    private static void expect(Class<? extends Exception> type, String name, Body body) {
        try {
            body.run();
            check(false, name + " (no exception thrown)");
        } catch (Exception e) {
            check(type.isInstance(e), name + (type.isInstance(e) ? "" : " (got " + e + ")"));
        }
    }
}
