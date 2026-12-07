# PRD — Smart Quiz & Study Tutor

**Course:** UM FOP Hackathon 2026 · **Track:** 1 – Student Learning & Education
**Team:** 4 members · **Submission:** 10 Dec 2026
**Backend:** Java · **Frontend:** Java Swing · **AI:** ILMU API
**Technical design:** see [SPEC.md](SPEC.md)

---

## 1. Problem

Students get long lecture notes (often PDF slides) and have no quick way to check whether they actually understand them. Re-reading is passive; making your own quiz takes time.

## 2. Solution (one line)

Upload lecture notes → the app writes a short summary and an exam-style quiz → the student answers → AI marks every answer and explains what was wrong or could be better.

## 3. Users

| Role | Can do |
|---|---|
| **Student** (only role) | Register, log in, create study sets from their notes, read notes, take quizzes, see marks and feedback, view history, retry quizzes. |

No admin role in this version.

## 4. Goals

1. Turn a lecture-note PDF into a one-page summary and a quiz in one step.
2. Mark every answer (including short answers) and explain mistakes.
3. Keep all data in `.txt` files so it survives restarts.
4. Meet every mandatory rule in the brief (see §8).

## 5. Features (in scope)

### F1. Account
- Register and log in with username + password.
- Passwords stored as salted SHA-256 hashes.

### F2. Step 1 – make notes (core)
- **Primary input:** upload **1–5 files** (PDF and/or `.txt`) into one study set. Limits: about 30 PDF pages and 18 MB in total. All files go to the ILMU AI in one request; Java does not extract text from PDFs.
- **Fallback input:** paste text or pick a `.txt` file (max 50,000 characters) — for when a PDF can't be read.
- Optional **"Focus on"** box (e.g. "Chapter 3 – Recursion") so the AI only uses that part.
- One AI call writes the notes only. No quiz settings at this step.
- **Same files again → same notes:** if the student already has a study set made from exactly the same files (any order) and the same focus, that set is opened instead (no AI call, no duplicate).

### F3. Notes and step 2 – make quizzes
- One-page bullet-point summary grouped by topic. Shown in the app; **Export to .txt** button.
- **New notes with a focus…**: type a topic (e.g. "Hamming code") to make another set of notes from the same uploaded files, without uploading again. The old notes and their quizzes are kept; Home shows the focus next to the title.
- Beside the notes: the list of **quizzes made from these notes** (newest first) and **Make new quiz…**.
- Make new quiz asks, every time: **number of questions (5 / 10 / 15)**, **difficulty (Easy / Medium / Hard)** and **question types in %** (MCQ / True-False / Short Answer, steps of 10, must add up to 100; starts from the last quiz's settings, default 50/20/30). A type set to 0% is never used. The dialog shows the resulting counts, e.g. "= 5 MCQ, 2 True/False, 3 Short answer".
- The AI reads the original lecture files (not the summary), so questions can go beyond the summary. If it writes fewer questions than chosen, the app asks again for just the missing ones, so the quiz has exactly the number chosen.
- Sample notes are shared by everyone: a quiz made on a sample is saved in the student's own copy of it.

### F4. Take quiz
- One question at a time, Next / Previous.
- Cannot submit with unanswered questions (custom exception).

### F5. Marking and feedback
- After submit, **one AI call marks all answers** and returns per-question marks + feedback and a 2–3 line overall summary ("weak on X, revise Y").
- Java validates the AI's marks (question exists, 0 ≤ mark ≤ max) and computes the total.
- **If AI is unavailable:** Java marks MCQ and True/False itself; Short Answers show "Pending AI marking" with a **Mark now** button to finish later.

### F6. History and retry
- List of the student's study sets and past attempts with scores.
- **Retry same quiz** (no AI needed to generate).
- **New questions:** back on the notes screen, Make new quiz with any settings (reuses the saved lecture files).
- History shows which quiz (questions, difficulty) each attempt was for.
- **Delete** a study set from Home (asks first): removes its notes, all its quizzes, saved source files and their results. Sample sets cannot be deleted.

### F7. Offline / demo safety
- Every study set is saved and can be reopened offline.
- App ships with **1–2 sample study sets** (notes + quiz already generated) visible to every user.

## 6. Out of scope (this version)

- Exam mode / past-year question bank / admin role
- Web search for past-year papers
- Auto-splitting very large notes into chunks
- .docx / .pptx upload
- Timer mode

## 7. User flow

```
Login/Register → Home (my study sets + samples)
  → New Study Set: upload files (or paste text) + focus → [AI: notes]
  → Notes screen (Export .txt) + quiz list
      → Make new quiz… (questions, difficulty, type %) → [AI: quiz]   (repeat any time)
      → Start quiz
  → Quiz screen → Submit → [AI: marking + feedback]
  → Results screen (score, per-question feedback, summary)
      → Retry same quiz | Back to notes and quizzes | Home
Home → History → open past attempt (read-only results)
```

## 8. Mandatory brief rules → how we meet them

| Rule | How |
|---|---|
| Java backend only | All logic, AI calls, marking validation, file I/O in Java |
| GUI | Java Swing, connected by direct method calls to backend classes |
| No Java Collections | Plain arrays + `int count` in every manager class |
| Inheritance & polymorphism | `Question` → `MCQQuestion` / `TrueFalseQuestion` / `ShortAnswerQuestion`; `User` → `Student` |
| Custom exceptions | 10 custom exceptions under one base class (see SPEC §5) |
| File I/O | All data in `data/*.txt`; reloaded on start |
| AI feature | ILMU generates notes + quiz, marks answers, explains mistakes |

## 9. Success criteria (for the demo video)

- Upload a sample PDF → notes + quiz appear.
- Take quiz → score + feedback appear for every wrong / weak answer.
- Close and reopen app → user, study sets and history are still there.
- Each custom exception can be triggered on purpose and shows a clear message.
- With network off → sample sets still open; MCQ/TF still marked.

## 10. Risks

| Risk | Mitigation |
|---|---|
| AI returns badly formatted text | Strict line format; Java parser rejects bad lines → `InvalidAIResponseException`; need ≥ 3 valid questions |
| No internet / API down during demo | Sample sets + Java fallback marking for MCQ/TF |
| PDF too large / scanned badly | 30-page / 18 MB limit; text-paste fallback |
| Request timeout (~110 s on ILMU) | Loading screen via `SwingWorker`; timeout → `AIServiceException` |
| AI marks inconsistently / wrong answer key | Java bounds-checks marks; disclaimer on results screen |
| API key leaks with the zip | Key read from `config.txt`, not hard-coded |

## 11. Open questions (check on Day 1)

1. Which ILMU model actually reads PDFs (likely `ilmu-vision-v1.3`) — test with the real key.
2. How much credit is on the ILMU key.
3. Course / lecturer policy on using AI tools to build the project.
