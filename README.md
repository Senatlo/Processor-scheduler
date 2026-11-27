# Interactive CPU Scheduling Simulator

An educational Java desktop application (Swing) for building process workloads and simulating CPU scheduling with **FCFS**, **non-preemptive SJF** and **Round Robin**. Students can watch an animated, fully explained execution, compare the algorithms on identical inputs, and save scenarios, results and history in local CSV and text files.

**Al-Quds University.** Team: Adham SalahAldein and Osama Banat.

## Status

The current build opens on one scrollable page with Process Flow, CPU & Memory,
and Timeline and Results. The launch command is
`java -jar dist/cpu-scheduling-simulator.jar`.
The older `java -jar dist/cpu-scheduling-simulator-cpu-memory.jar` command
also opens the current build after packaging.

For the first CPU lesson, choose **Increment a memory value → Load Example**.
Open **Processes** and select P1 to preview its three instructions and final
values. Choose **FCFS → Run Simulation → Play** to see LOAD read 10,
ADD produce 11, and STORE write 11 back to memory. When you enter a process
by hand, the instruction preview updates as you type the burst length.

For custom arithmetic, open **Tools → Arithmetic lesson**. Enter two signed
whole numbers from −9999 to 9999, select **Add (+)** or **Subtract (−)**,
and choose **Run lesson → Play**. The CPU loads the first number, applies
the operation using the second, and stores the result in RAM X. Completion
shows the result. Scenario files and history retain both operands and the
operation.

Choose **Textbook example → Load Example**, pick **Round Robin** with quantum
**2**, and select **Run Simulation**. **Play** walks through each instruction.
Use **Pause**, **Previous**, and **Next** to review the steps. Open
**More Playback** for **Watch Highlights**, which shows
one instruction per process and jumps to the next demonstration. Set **Speed**
to change the pace. Open **Setup** to load a new example or choose a different
algorithm after a run.

To inspect the instructions manually, open **CPU & Memory** and use
**Step Instruction Stage**. Five stages load 10 into P1's accumulator. **Step
Scheduler** commits that instruction. At scheduler time 5, P1 resumes STORE.
Memory Access previews X=11, and the committed value becomes 11 after the
scheduler step. [Test evidence](docs/04-quality/test-execution-report.md)

## Constraints
- Java SE 17 standard library only.
- Swing/AWT for the user interface.
- Local CSV and plain-text files only: no database of any kind, and no network.
- Runs offline.
- Built, tested and packaged with `javac`, `java` and `jar` only.
- Tests use a self-contained Java runner.

## Build and run
The build commands are defined in [build-and-release.md](docs/05-delivery/build-and-release.md). In summary:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/build.ps1 test
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/build.ps1 package
java -jar dist/cpu-scheduling-simulator.jar
```

Close running copies before rebuilding the JAR or using the same data directory
with this release. Previous preview JARs use an earlier history implementation.

Build with JDK 17. In Git Bash, use `bash scripts/build.sh test` or `package`.
The packaged JAR needs Java 17 or newer and runs offline. Data is created on demand in `data/` under the working
directory; override it with `java -Dcpusim.dataDir="D:/temp/cpusim-data" -jar dist/cpu-scheduling-simulator.jar`.

The textbook Round Robin example shows `P3, P1` in the ready queue at time 2.
Open **Tools → Compare** to compare all three algorithms or **Tools → History**
to reopen saved runs.

The [university report](docs/published/university/University-Project-Report.docx),
[technical report](docs/published/technical/Technical-Documentation-SRS.docx), and
[combined diagrams](docs/published/Project-Diagrams.pdf) describe the 27 November 2026 build. Full manual testing,
keyboard-only review, classmate usability, presentation-computer checks and academic acceptance remain open.

## Repository layout
```text
docs/        documentation (start at docs/README.md)
src/         application source (packages under scheduler.*)
test/        tests and the self-contained test runner
examples/    sample scenario CSV files
scripts/     build wrappers that call javac / java / jar only
```
