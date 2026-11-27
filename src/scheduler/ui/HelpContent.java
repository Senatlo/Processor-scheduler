package scheduler.ui;

/** Offline help, reviewed against DES-03; no remote resources are loaded. */
public final class HelpContent {
    public static final String[] TOPICS = {"Getting Started", "FCFS", "SJF (non-preemptive)", "Round Robin",
        "Metrics and Definitions", "Playback Controls", "Files and History", "Keyboard Shortcuts",
        "Assumptions and Limitations", "CPU & Memory"};
    private static final String[] TEXT = {
        "<ol><li>Add processes in Process Manager, or load an example.</li><li>Choose an algorithm in Scheduling Simulator and Run Simulation (Ctrl+R).</li><li>Play (Ctrl+P) or Step (Ctrl+T) to watch the queue, process states and decisions.</li><li>Compare All Algorithms (Ctrl+M), then export or save the run to history.</li></ol>",
        "<p>First Come, First Served chooses the earliest arrival. Equal arrivals follow input order. A running process finishes its burst before another runs (non-preemptive).</p>",
        "<p>Shortest Job First chooses the shortest burst among processes that have arrived when the CPU becomes free. Ties use arrival time, then input order. It is non-preemptive: a later short process cannot interrupt a running process.</p>",
        "<p>Round Robin dispatches from the front of the ready queue for up to the quantum. Arrivals during a slice join the back. At a quantum boundary, new arrivals join <b>before</b> the expired process is requeued. Completion at that boundary does not cause requeue. Consecutive slices remain separate, including repeated slices of one process.</p>",
        "<p>Turnaround = completion - arrival.<br>Waiting = turnaround - burst.<br>Response = first start - arrival.<br>Averages divide exact integer totals by process count.<br>Makespan is the final completion time Cmax.<br>CPU utilization = 100 × busy time / Cmax.<br>Throughput = process count / Cmax.</p><p>The observation window is 0..Cmax, including initial and internal idle time. There is no trailing idle time. Values displayed at two decimals do not determine ties; comparisons use exact totals.</p>",
        "<p>Play follows process transfers and shows each CPU instruction. Pause freezes the current step. "
            + "Next and Previous move one walkthrough step at a time. More Playback contains Play Schedule, "
            + "Step Scheduler, Reset, Skip to End, Save to History and the other guides. Setup reopens the example "
            + "and algorithm controls. Speed changes how quickly the run plays.</p>"
            + "<p>Show upcoming slices previews future work as outlines. The event table contains events at or before the clock time.</p>",
        "<p>Scenarios are UTF-8 CSV with ID, arrival and burst columns plus optional name and quantum settings. Saving preserves input order. Exports include complete results, an explanatory event log, or a comparison CSV. History stores scenario copies and metrics locally, then recalculates when reopened. A warning identifies edited or missing history data.</p><p>Atomic replacement is required for file publication. If the filesystem does not support it, the save is refused. Failed writes preserve in-memory work. Save before exiting when prompted.</p>",
        "<p>Ctrl+N New; Ctrl+O Open; Ctrl+S Save; Ctrl+Shift+S Save As; Ctrl+Q Exit.<br>Ctrl+1..5 switch tabs.<br>Ctrl+R Run; Ctrl+P Play/Pause; Ctrl+T Step; Ctrl+Shift+R Reset playback; Ctrl+E Skip to End; Ctrl+M Compare.<br>F1 Getting Started.<br>Process form: Enter Add/Update, Esc Clear.<br>Process table: Delete removes rows, Alt+Up/Down reorders.<br>History table: Enter opens the selected entry.<br>Tab and Shift+Tab move focus.</p>",
        "<p>A deterministic single CPU is simulated; these processes are data, not operating-system threads. Bursts are known integers. No I/O blocking, context-switch cost, priority, aging, real-time deadlines or multiprocessor scheduling is modelled.</p><p>Limits: 100 processes, arrival 0..10000, burst 1..1000, quantum 1..1000, at most 10000 process execution slices. IDs are case-insensitively unique. The application uses Java SE 17, Swing and local CSV/text files only. No network or database is required.</p>",
        "<p><b>Teaching model:</b> each process has a symbolic program repeating LOAD R0,[X], ADD R0,#1, "
            + "STORE [X],R0. One scheduled CPU unit illustrates one instruction. A short burst can end before STORE. "
            + "There is no real ISA encoding, pipeline, cache, virtual memory or hardware timing model.</p>"
            + "<p>PC is the program counter (the instruction address); IR is the instruction register; R0 is our "
            + "single accumulator. MAR holds the memory address and MDR the instruction/data word in this model. "
            + "The control unit decodes instructions and the ALU computes arithmetic or a data address.</p>"
            + "<p>Fetch reads code into IR. Decode identifies the operation. Execute uses the ALU. Memory Access "
            + "reads RAM for LOAD, writes a RAM preview for STORE, and is bypassed for ADD. Write-back puts a "
            + "LOAD/ADD result into R0; STORE has no register result. PC advances by four illustrative bytes.</p>"
            + "<p>Open CPU &amp; Memory to pause scheduler playback. Step Instruction Stage advances the preview. "
            + "CPU Options contains Play cycle, Reset cycle, the process selector, and the transfer animation setting. "
            + "Step Scheduler completes the unit and derives the new committed PC/R0/RAM. Follow CPU selects the "
            + "running process; other selections expose saved contexts without executing them. Each process has "
            + "private X, PC and R0; switching retains these values with no added scheduling cost.</p>"
            + "<p>Address and control buses go from CPU to RAM. The data bus carries fetched instructions/LOAD data "
            + "toward CPU, and STORE data toward RAM. Highlighted paths describe only the selected stage. "
            + "RAM &amp; Contexts separates committed values at scheduler t from the cycle preview. Animate buses "
            + "can be disabled. This view follows a simplified five-stage teaching organization; see DES-08 for "
            + "the project conventions and Cornell CS 3410/RISC-V source provenance.</p>"
    };
    private HelpContent() { }
    public static String html(int topic) {
        return "<html><body style='font-family:sans-serif;padding:12px'><h1>" + TOPICS[topic] + "</h1>" + TEXT[topic] + "</body></html>";
    }
}
