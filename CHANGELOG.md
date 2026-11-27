# Changelog

All notable changes to this project are recorded here. The format follows "Keep a Changelog". The application uses Semantic Versioning; file formats carry their own `format_version`.

## [Unreleased]

### 2026-11-17 — CPU & Memory teaching lesson (CR-06)
- Added symbolic per-process LOAD/ADD/STORE programs, private RAM, saved PC/R0, IR/MAR/MDR and ALU values.
- Added individual five-stage lesson controls, animated buses/internal transfer highlights, committed-versus-preview
  RAM tables, context-switch inspection and offline explanations. Scheduling decisions/metrics/formats are unchanged.
- Added six requirement/test IDs and nine executable checks: 215/215 pass. Real LOAD/ADD/STORE desktop actions,
  RAM values and actual diagram/table captures checked (QA-05 §8). New JAR: `cpu-scheduling-simulator-cpu-memory.jar`.

### 2026-11-17 — Process Flow GUI enhancement (CR-05)
- Added the default Arrivals → Ready Queue → CPU → Completed view, event-order travelling markers and RR return
  line; animation toggle, replay, pause/resume and static reset/skip retain the immutable scheduling result.
- Kept the Gantt/queue/state views in Timeline and Queue; compact controls and responsive station heights keep
  the return path visible at 1024×700. Actual 1280×800 and 1024×700 window captures reviewed (QA-05 §7).
- All 206 registered tests pass. Enhanced JAR is `cpu-scheduling-simulator-flow.jar` because the original target
  was locked by another process; the running original was not closed or modified.

### 2026-11-17 — Functional local candidate
- Implemented CSV codec and strict scenario loading, atomic-only writes, logging and rollover, exact-format
  exports, recoverable local history, compute/apply controller integration and tested playback.
- Added the five-tab Swing app, charts and tables, examples/help, file dialogs and save-before-open protection.
- Added six example files and tests: 199/199 passed in PowerShell and Git Bash; real desktop/dialog smoke passed;
  local JAR built and launched from an isolated working directory (QA-05 §6).
- Full manual, keyboard/visual/classmate/lab acceptance and student review remain open. Published Word/PDF and
  rendered diagram labels still represent the October snapshot. No final-release acceptance claim or automatic commit.

### Added
- 2026-10-23 — **Documentation version 0.8** (focused quality pass; documentation and publishing tools only):
  - Word finalization now fails for a missing required layout style and records style examination or a legitimate unused-style reason; orphan headings/captions still fail the run;
  - status claims are checked against QA-02, QA-05, DES-01 and `src/`; deliberate missing-style, orphan, planned-as-implemented, unexecuted-as-passed, stale no-tests-run and contradictory-coverage fixtures are rejected;
  - regenerated ten DOCX files and matching PDFs verified with 298 publishing checks passed and 0 failed; the self-test recorded 38 of 38 expected outcomes;
  - Chapter Four–Six reference-note blank pages, the prior technical single-row page and identifier-breaking layout were repaired; professor-review export/page references were refreshed.

  No application code changed, no application test was rerun, and Phase C remains unapproved.
- 2026-10-16 — Documentation baseline v0.1 (see [docs/README.md](docs/README.md)). It covers:
  - planning, requirements and design;
  - the test specification, with hand-calculated fixtures F-01…F-11 (F-11 added after the planner review);
  - the traceability matrix;
  - delivery guides;
  - the university submission drafts.

  No application code exists yet.
- 2026-10-16/17 — Documentation review applied:
  - the 25 ECC planner findings, resolved as recorded in QA-08 §4.2;
  - the preliminary verification package (QA-09), with the fixtures, transcribed expectations and the cross-check tool and its outputs;
  - the implementation plan (DEL-05).
- 2026-10-18 — CR-02: atomic-only file saving and related documentation corrections; first publishing tools and university narrative (prepared with Codex). The Word run was interrupted.
- 2026-10-19 — Documentation version 0.4. Publishing repaired and completed:
  - two DOCX tracks: the technical volume, the complete university report, and 8 separate university files;
  - PDF previews;
  - university language revised for beginners;
  - Sommerville citations verified at page level;
  - constraint attribution corrected in the charter;
  - the findings of a read-only chapter review (general-purpose subagent) applied;
  - an ECC `code-reviewer` review of the publishing tools, with its findings verified and resolved (QA-08 §9.4);
  - layout fixes from rendered-page inspection;
  - a second pass: the Open-scenario figure label aligned with DES-06, a Word orphan check, link and character checks, and an open-file guard in both publishing tools;
  - final publishing checks: 182 passed, 0 failed.

  No application code exists. Application tests remain Not executed.
- 2026-10-19 — **Phase A (foundations) implemented**, under the user's Phase-A-only approval (PLN-05 D-19). It covers:
  - the domain model and `Limits`;
  - `Formats`;
  - `ScenarioValidator`, with the DES-04 §7 messages;
  - the scheduling interface and contracts;
  - `ScenarioEditor`;
  - the built-in examples EX-1…EX-6;
  - the self-contained `TestRunner`;
  - the architecture scans;
  - the fixtures;
  - the `scripts/build.ps1` and `scripts/build.sh` wrappers;
  - a local Git repository, with no remote and no commits.

  Final runs: 64 tests, 64 passed, 0 failed, exit code 0 (QA-05 runs #7 and #8). Defects DEF-01 and DEF-02 were fixed. The CR-03 documentation clarifications were made before coding. Documentation v0.5 was regenerated (183 publishing checks passed), including a fix for backslashes lost in table cells.

  The scheduling algorithms, file storage and the GUI are not implemented, and their tests remain Not executed.
- 2026-10-19 — **Phase B (scheduling engine) implemented**, under the user's Phase-B-only approval (PLN-05 D-20). It covers:
  - FCFS, non-preemptive SJF and Round Robin, following DES-03 exactly (tie rules, SJF eligibility at the decision instant, RR-1…RR-4, explicit idle slices, the §6.2 event order and snapshots after all events at an instant);
  - `SchedulerEngine`, with the empty-input and slice-limit checks and the trace invariant check;
  - `MetricsCalculator`, `TraceInvariantChecker`, `ComparisonService` and `SnapshotCalculator`;
  - 12 new test suites, including a tick-by-tick reference simulator, an independent invariant checker and 1 000 seeded workloads per algorithm.

  Final runs: 131 tests, 131 passed, 0 failed, exit code 0 (QA-05 runs #15 and #16). Eight mutants were all detected. Defect DEF-03 (missing-process reporting) was found by the ECC review and fixed. The CR-04 documentation clarifications were made before the matching code.

  Documentation v0.6 was regenerated through the existing safeguards (QA-08 §11). The Word step caught a control character in a source file, and the page scan found two nearly empty pages. An outdated front-matter sentence of the generator was also corrected. All were fixed before the final build.

  File storage, the GUI and playback controls are not implemented, and their tests remain Not executed.
- 2026-10-19/20 — **Documentation version 0.7** (documentation and publishing tools only; no application code changed, no application test re-run). It covers:
  - the raw Phase A/B console logs preserved byte for byte with SHA-256 checksums and provenance (`docs/04-quality/evidence/`, QA-05-EV);
  - 26 figures redrawn as vector SVG with PNG fallback, with status labels (implemented, planned, mixed view, wireframe) and a figure catalogue; DES-06 v0.2 aligned with them;
  - the university report completed: system and tools, data structures, interfaces, pseudocode, the worked F-01 example, five wireframes, defects, evaluation, risks and maintenance, and the Appendix G figure inventory;
  - documentation corrections: DES-01 `AppLog` and reliability wording, the DES-03 RR-2 rationale (rule unchanged), the DES-02 scenario multiplicity, the DEL-07 technical-debt text, and the attribution of work and approvals in the report;
  - citations pp. 87, 155 and 207 verified; Dijkstra and Boehm marked as secondary citations;
  - publishing tools: SVG embedding, figure markers with guards, explicit table captions, a wider source manifest, and new verifier checks (243 publishing checks passed, 0 failed);
  - three AI review agents (diagram accuracy, report readability, publishing quality); the audit table is in QA-08 §12.

  Phase C remains unapproved.
