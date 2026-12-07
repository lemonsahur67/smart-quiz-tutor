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
        check(sample != null && sample.getQuizCount() == 1 && sample.getQuiz(0).getCount() == 10, "old-format sample loads as 1 quiz of 10 questions");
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
        Quiz five = StudySetManager.pick(spare, 5, Quiz.DEFAULT_MIX);
        check(five.getCount() == 5 && five.get(2).getText().equals("m3") && five.get(3).getText().equals("t1")
                && five.get(4).getText().equals("s1") && five.get(4).getNumber() == 5, "pick keeps 5 with 3/1/1 mix");
        Quiz fill = StudySetManager.pick(AIResponseParser.parseQuiz("===NOTES===\nn\n===QUIZ===\n"
                + "MCQ|m1|a|b|c|d|A\nMCQ|m2|a|b|c|d|A\nMCQ|m3|a|b|c|d|A\nMCQ|m4|a|b|c|d|A\nMCQ|m5|a|b|c|d|A\n"), 5, Quiz.DEFAULT_MIX);
        check(fill.getCount() == 5, "pick fills a missing type with leftovers");
        Quiz mcqOnly = StudySetManager.pick(spare, 5, new int[] {100, 0, 0});
        check(mcqOnly.getCount() == 4 && mcqOnly.get(3).getType().equals("MCQ"), "pick never uses a 0% type");

        // 2b. chosen question-type percentages
        int[] mixA = AIService.questionMix(10, new int[] {100, 0, 0}), mixB = AIService.questionMix(5, new int[] {0, 50, 50}),
              mixC = AIService.questionMix(12, new int[] {30, 30, 40});
        check(mixA[0] == 10 && mixA[1] == 0 && mixA[2] == 0, "mix 100/0/0 -> 10/0/0");
        check(mixB[0] == 0 && mixB[1] + mixB[2] == 5 && mixB[1] >= 2 && mixB[2] >= 2, "mix 0/50/50 of 5 -> no MCQ, split 3/2");
        check(mixC[0] + mixC[1] + mixC[2] == 12 && mixC[0] >= 3 && mixC[1] >= 3 && mixC[2] >= 4, "mix 30/30/40 of 12 adds up");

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
        StudySet set = new StudySet("S0001", "user1", "Arrays", "TEXT", "S0001.txt", "", "2026-12-07T10:00");
        set.setNotes("line one\nline | two");
        Quiz q1 = AIResponseParser.parseQuiz(GOOD_REPLY), q2 = AIResponseParser.parseQuiz(GOOD_REPLY);
        q1.setInfo("Q0001", "S0001", "MEDIUM", Quiz.DEFAULT_MIX, "2026-12-07T10:01");
        q2.setInfo("Q0002", "S0001", "HARD", new int[] {70, 0, 30}, "2026-12-07T10:02");
        set.addQuiz(q1);
        set.addQuiz(q2);
        sets.add(set);
        sets.save(set);
        StudySetManager sets2 = new StudySetManager(noKeyAi);
        sets2.load();
        StudySet back = sets2.findById("S0001");
        check(back != null && back.getNotes().equals("line one\nline | two") && back.getQuizCount() == 2
                && back.getQuiz(0).getCount() == 3 && back.getQuiz(1).getCount() == 3, "study set + notes + 2 quizzes reload");
        check(back != null && back.getQuiz(0).get(0).correctAnswerText().equals("B) 0"), "reloaded MCQ keeps answer");
        check(back != null && back.getQuiz(1).getDifficulty().equals("HARD") && back.getQuiz(1).getMix()[0] == 70
                && back.getQuiz(1).getMix()[1] == 0 && back.quizzesNewestFirst()[0] == back.getQuiz(1),
                "each quiz keeps its own difficulty and mix; newest listed first");
        StudySet oldLine = StudySet.fromLine("S0098|u|t|TEXT|S0098.txt||EASY|d|10/0/90");
        check(oldLine.getQuizCount() == 1 && oldLine.getQuiz(0).getQuizId().equals("S0098")
                && oldLine.getQuiz(0).getMix()[2] == 90, "old one-quiz line loads as a set with one quiz");
        expect(EmptyNotesException.class, "empty notes", () -> sets.createFromText("user1", null, "  ", ""));
        expect(NotesTooLongException.class, "notes over 50,000 chars",
                () -> sets.createFromText("user1", null, "x".repeat(StudySetManager.MAX_TEXT_CHARS + 1), ""));
        expect(UnsupportedFileException.class, "unsupported .docx", () -> sets.createFromFiles("user1", new File[] {new File("notes.docx")}, ""));
        expect(EmptyNotesException.class, "no file chosen", () -> sets.createFromFiles("user1", new File[0], ""));
        expect(InvalidInputException.class, "more than " + StudySetManager.MAX_FILES + " files",
                () -> sets.createFromFiles("user1", new File[StudySetManager.MAX_FILES + 1], ""));
        File txt1 = tmp.resolve("ch1.txt").toFile(), txt2 = tmp.resolve("ch2.txt").toFile();
        Files.writeString(txt1.toPath(), "Chapter 1 notes");
        Files.writeString(txt2.toPath(), "Chapter 2 notes");
        expect(UnsupportedFileException.class, "one bad file among several",
                () -> sets.createFromFiles("user1", new File[] {txt1, new File("notes.docx")}, ""));
        expect(AIServiceException.class, "two .txt files reach the AI call",
                () -> sets.createFromFiles("user1", new File[] {txt1, txt2}, ""));
        File[] added = FileManager.addUnique(new File[] {txt1}, new File[] {txt2, txt1, new File(txt2.getPath())});
        check(added.length == 2 && added[0] == txt1 && added[1] == txt2, "adding files skips ones already chosen");
        String content = AIService.pdfContent("extra text", new byte[][] {{1}, {2}});
        check(content.split("\"image_url\":\\{").length - 1 == 2 && content.contains("extra text"),
                "two PDFs + text go in one request");
        expect(AIServiceException.class, "no API key (notes)", () -> sets.createFromText("user1", null, "notes", ""));
        expect(InvalidInputException.class, "bad question count", () -> sets.generateQuiz(set, "user1", 7, "EASY", Quiz.DEFAULT_MIX));
        expect(InvalidInputException.class, "bad difficulty", () -> sets.generateQuiz(set, "user1", 5, "SUPER", Quiz.DEFAULT_MIX));
        expect(InvalidInputException.class, "percentages not adding to 100",
                () -> sets.generateQuiz(set, "user1", 5, "EASY", new int[] {50, 20, 20}));
        expect(InvalidInputException.class, "percentage not a whole ten",
                () -> sets.generateQuiz(set, "user1", 5, "EASY", new int[] {55, 15, 30}));
        expect(exception.DataFileException.class, "quiz needs the saved lecture files",
                () -> sets.generateQuiz(set, "user1", 5, "EASY", Quiz.DEFAULT_MIX));

        // 8b. same files again -> same notes (found by comparing the saved source copies)
        FileManager.saveSource("S0001.txt", "Arrays notes".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        byte[][] same = {"Arrays notes".getBytes(java.nio.charset.StandardCharsets.UTF_8)};
        check(sets.findSameSource("user1", same, "") == set, "same file + focus finds the earlier set");
        check(sets.findSameSource("user1", same, "Chapter 2") == null, "different focus is not a match");
        check(sets.findSameSource("user1", new byte[][] {{1, 2}}, "") == null, "different file is not a match");
        check(sets.findSameSource("user2", same, "") == null, "another user's set is not a match");
        int setsBefore = sets.getCount();
        check(sets.createFromText("user1", null, "Arrays notes", "") == set && sets.getCount() == setsBefore,
                "uploading the same notes again opens the existing set (no AI call)");
        expect(AIServiceException.class, "no API key (quiz)", () -> sets.generateQuiz(set, "user1", 5, "EASY", Quiz.DEFAULT_MIX));

        // 8c. new notes with a focus from the same saved files: same focus opens the set, a new focus reaches the AI
        check(sets.notesWithFocus(set, "user1", "") == set, "notes with the same focus open the existing set");
        expect(AIServiceException.class, "notes with a new focus reach the AI", () -> sets.notesWithFocus(set, "user1", "Loops"));

        // 8d. the AI writes too few questions (live: 11 of 17 from PDFs) -> top-up call asks only for what is missing
        String[] script = {"===QUIZ===\nMCQ|m1|a|b|c|d|A\nMCQ|m2|a|b|c|d|A\nMCQ|m3|a|b|c|d|A\n",
                           "===QUIZ===\nTF|t1|TRUE\nSA|s1|long answer\nthat continues\n"};
        int[] calls = {0};
        String[] lastAsk = {""};
        AIService fake = new AIService(new Config()) {
            @Override
            public String generateQuiz(String text, byte[][] pdfs, int[] counts, String d, String f, String avoid) {
                lastAsk[0] = counts[0] + "/" + counts[1] + "/" + counts[2] + (avoid.contains("m1") ? " avoid" : "");
                return script[Math.min(calls[0]++, 1)];
            }
        };
        StudySetManager topUp = new StudySetManager(fake);
        topUp.load();
        Quiz full = topUp.generateQuiz(topUp.findById(set.getSetId()), "user1", 5, "EASY", Quiz.DEFAULT_MIX);
        check(full.getCount() == 5 && calls[0] == 2, "top-up call fills a short quiz to exactly 5");
        check(lastAsk[0].equals("0/3/3 avoid"), "top-up asks only for the missing types and lists questions to avoid");
        check(full.get(4).correctAnswerText().equals("long answer that continues"), "answer broken over two lines is joined");
        check(AIResponseParser.parseQuiz("===QUIZ===\nTF|t|TRUE\n", 1).getCount() == 1, "a top-up may return one question");
        // 8e. Home list: sets from the same files stay together, the one with no focus first
        FileManager.saveSource("S0060.txt", "Arrays notes".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        FileManager.saveSource("S0061.txt", "Other notes".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        StudySet focused = new StudySet("S0060", "user1", "Arrays", "TEXT", "S0060.txt", "Loops", "d");
        StudySet other = new StudySet("S0061", "user1", "Other", "TEXT", "S0061.txt", "", "d");
        sets.add(focused);
        sets.add(other);
        StudySet[] home = sets.listFor("user1");
        int at = -1;
        for (int i = 0; i < home.length; i++) if (home[i] == set) at = i;
        check(home[0] == other && at > 0 && at + 1 < home.length && home[at + 1] == focused,
                "Home groups notes from the same files, no-focus first");
        check(sets.sameFiles(set, focused) && !sets.sameFiles(set, other), "same files recognised by content");

        String prompt = AIService.quizPrompt(new int[] {0, 2, 2}, "EASY", "", "- m1\n");
        check(prompt.contains("Do NOT write any MCQ") && prompt.contains("DIFFERENT") && prompt.contains("exactly 4 lines"),
                "quiz prompt: per-type counts and questions to avoid");

        // 9. attempts: unanswered, fallback marking, save/reload
        AttemptManager attempts = new AttemptManager(noKeyAi);
        expect(UnansweredQuestionException.class, "unanswered questions", () -> attempts.submit("user1", back, back.getQuiz(0).copyBlank()));
        Attempt a = attempts.submit("user1", back, answer(back.getQuiz(0).copyBlank(), "B", "TRUE", "my answer"));
        check(a.isPending() && a.getScore() == 1 && a.getTotal() == 5 && a.getQuizId().equals("Q0001"), "AI down: MCQ/TF marked by Java, SA pending");
        AttemptManager attempts2 = new AttemptManager(noKeyAi);
        attempts2.load();
        Attempt a2 = attempts2.listFor("user1").length == 1 ? attempts2.listFor("user1")[0] : null;
        Quiz shown = back.getQuiz(0).copyBlank();
        if (a2 != null) a2.applyTo(shown);
        check(a2 != null && a2.isPending() && a2.getScore() == 1, "attempt reloads");
        check(shown.get(0).getStudentAnswer().equals("B") && shown.get(2).getFeedback().equals("Pending AI marking."),
                "answers and feedback reload");

        // 9b. deleting a study set removes its files and its attempts
        StudySet sampleSet = new StudySet("S0050", StudySet.SAMPLE_OWNER, "Sample", "TEXT", "S0050.txt", "", "d");
        sets.add(sampleSet);
        expect(InvalidInputException.class, "sample set cannot be deleted", () -> sets.delete(sampleSet, "user1"));
        expect(InvalidInputException.class, "another user's set cannot be deleted", () -> sets.delete(set, "user2"));
        sets.delete(set, "user1");
        int removed = attempts.deleteForSet(set);
        StudySetManager sets3 = new StudySetManager(noKeyAi);
        sets3.load();
        AttemptManager attempts3 = new AttemptManager(noKeyAi);
        attempts3.load();
        check(sets3.findById("S0001") == null && !Files.exists(tmp.resolve("notes").resolve("S0001.txt"))
                && !Files.exists(FileManager.sourcePath("S0001.txt")), "deleted set, notes and source stay gone after reload");
        check(removed == 1 && attempts3.listFor("user1").length == 0, "the deleted set's attempts are removed");

        // 10. AI HTTP helpers
        String body = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"reasoning_content\":\"skip\","
                + "\"content\":\"Hi \\\"there\\\"\\nA\\u00e9\"}}]}";
        check(AIService.extractContent(body).equals("Hi \"there\"\nAé"), "extractContent unescapes JSON");
        int[] m5 = AIService.questionMix(5, Quiz.DEFAULT_MIX), m10 = AIService.questionMix(10, Quiz.DEFAULT_MIX), m15 = AIService.questionMix(15, Quiz.DEFAULT_MIX);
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
