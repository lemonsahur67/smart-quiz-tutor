# Smart Quiz & Study Tutor

**WIX1002 FOP Hackathon 2026 · Track 1: Student Learning & Education · Team NO BUG**

A Java Swing desktop app that turns lecture notes into a full study loop with the ILMU AI. Upload a PDF or text notes, get AI study notes and a quiz (MCQ, True/False, short answer), then have your answers marked with an explanation for every mistake. All data is saved in `.txt` files and reloads when you restart the app.

| | |
|---|---|
| Demo video (6:55) | [Google Drive](https://drive.google.com/file/d/1pcx8xaXYt4xANgs_EmG6mT1KQxdjeHTg/view?usp=drive_link) · [also in this repo](<NOBUG Smart Quiz Tutor - Final Video.mp4>) |
| Project report | [PDF on Google Drive](https://drive.google.com/file/d/1FNAXzzP1kFZJTiupKvLTjB_YIexqJklH/view?usp=sharing) · [DOCX in this repo](NOBUG_T1_SmartQuizTutor_Report.docx) |
| Slides | [Smart Quiz Tutor - Presentation.pptx](<Smart Quiz Tutor - Presentation.pptx>) |
| Source code | [`SmartQuizTutor/`](SmartQuizTutor) (full instructions in its [README](SmartQuizTutor/README.md)) |

## Run it

1. In `SmartQuizTutor/`, copy `config.example.txt` to `config.txt` and replace `PUT_YOUR_KEY_HERE` with an ILMU API key from https://console.ilmu.ai. Without a key, the app still opens the sample study set.
2. **With JDK 17+**, run from `SmartQuizTutor/`:
   ```
   javac --release 17 -encoding UTF-8 -d out (Get-ChildItem -Recurse src -Filter *.java).FullName
   java -cp out gui.MainFrame
   ```
   On macOS/Linux, use `$(find src -name "*.java")` in place of the PowerShell part.
3. **Without Java**, run `docker compose up --build` in `SmartQuizTutor/`, then open http://localhost:6080/vnc.html?autoconnect=1&resize=scale

There is no test account: click **Register** on the login screen to make one.

## Team NO BUG

| Member | Matric No. | Role |
|---|---|---|
| Wong Kaishen | 26056613 | Leader |
| Xu An Yang | 25065546 | Member |
| Yu Ze Yu | 25008010 | Member |
| Hong Bin Rui | 25007530 | Member |

Lecturer: Dr Mohamad Hazim bin Md Hanif
