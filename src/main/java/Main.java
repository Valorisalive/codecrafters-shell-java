import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class Main {
    private static final List<String> BUILTINS = Arrays.asList("exit", "echo", "type", "cd", "pwd", "jobs");

    /** Tracks a background job: its sequential job number, the OS process, and the command line. */
    private static class Job {
        final int jobNumber;
        final Process process;
        final String commandLine;

        Job(int jobNumber, Process process, String commandLine) {
            this.jobNumber = jobNumber;
            this.process = process;
            this.commandLine = commandLine;
        }
    }

    private static final List<Job> BACKGROUND_JOBS = new ArrayList<>();

    public static void main(String[] args) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));

        while (true) {
            reapFinishedJobs(System.out);
            System.out.print("$ ");
            String input = reader.readLine();
            if (input == null) {
                break;
            }
            if (input.trim().isEmpty()) {
                continue;
            }

            try {
                if (handleCommand(input)) {
                    break;
                }
            } catch (Exception e) {
                System.err.println("Error executing command: " + e.getMessage());
            }
        }
    }

    private static boolean handleCommand(String input) throws Exception {
        List<String> rawTokens = parseInput(input.trim());

        // Check for a trailing '&' token indicating the command should run in the background.
        boolean runInBackground = false;
        if (!rawTokens.isEmpty() && rawTokens.get(rawTokens.size() - 1).equals("&")) {
            runInBackground = true;
            rawTokens = new ArrayList<>(rawTokens.subList(0, rawTokens.size() - 1));
        }

        List<String> commandArgs = new ArrayList<>();
        String stdoutFile = null;
        String stderrFile = null;
        boolean appendStdout = false;
        boolean appendStderr = false;

        // Parse tokens for redirection configurations
        for (int i = 0; i < rawTokens.size(); i++) {
            String token = rawTokens.get(i);

            if (token.equals(">") || token.equals("1>")) {
                if (i + 1 < rawTokens.size()) {
                    stdoutFile = rawTokens.get(++i);
                    appendStdout = false;
                }
            } else if (token.equals(">>") || token.equals("1>>")) {
                if (i + 1 < rawTokens.size()) {
                    stdoutFile = rawTokens.get(++i);
                    appendStdout = true;
                }
            } else if (token.equals("2>")) {
                if (i + 1 < rawTokens.size()) {
                    stderrFile = rawTokens.get(++i);
                    appendStderr = false;
                }
            } else if (token.equals("2>>")) {
                if (i + 1 < rawTokens.size()) {
                    stderrFile = rawTokens.get(++i);
                    appendStderr = true;
                }
            } else {
                commandArgs.add(token);
            }
        }

        if (commandArgs.isEmpty()) return false;

        String baseCommand = commandArgs.get(0);
        
        // --- Setup Output Redirection Streams ---
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        PrintStream outStream = originalOut;
        PrintStream errStream = originalErr;
        FileOutputStream outRedirectFile = null;
        FileOutputStream errRedirectFile = null;

        try {
            if (stdoutFile != null) {
                File outFile = resolveFile(stdoutFile);
                if (outFile.getParentFile() != null) outFile.getParentFile().mkdirs();
                outRedirectFile = new FileOutputStream(outFile, appendStdout);
                outStream = new PrintStream(outRedirectFile);
            }
            if (stderrFile != null) {
                File errFile = resolveFile(stderrFile);
                if (errFile.getParentFile() != null) errFile.getParentFile().mkdirs();
                errRedirectFile = new FileOutputStream(errFile, appendStderr);
                errStream = new PrintStream(errRedirectFile);
            }

            // --- Structural Path Routing ---
            if (BUILTINS.contains(baseCommand)) {
                if (baseCommand.equals("exit")) {
                    return true;
                } else if (baseCommand.equals("cd")) {
                    handleCd(commandArgs, errStream);
                } else if (baseCommand.equals("type")) {
                    handleType(commandArgs, outStream);
                } else if (baseCommand.equals("echo")) {
                    handleEcho(commandArgs, outStream);
                } else if (baseCommand.equals("pwd")) {
                    handlePwd(outStream);
                } else if (baseCommand.equals("jobs")) {
                    handleJobs(outStream);
                }
            } else {
                // --- Handle External Programs Safely ---
                // ProcessBuilder execs using command().get(0) as BOTH the binary path to launch
                // AND argv[0] seen by the child -- Java gives no native way to set these independently.
                // To preserve the user-typed name as argv[0] (matching real shell behavior),
                // we exec via the shell's "exec -a <argv0> <path> <args...>" form, which lets us
                // override argv[0] explicitly while still launching the resolved binary.
                String resolvedPath = findExecutableInPath(baseCommand);

                if (resolvedPath == null) {
                    // Report "command not found" ourselves -- don't let bash's `exec` discover
                    // and report the failure, since its error format differs from the shell's.
                    errStream.println(baseCommand + ": command not found");
                } else {
                    List<String> shellCmd = new ArrayList<>();
                    shellCmd.add("/bin/bash");
                    shellCmd.add("-c");
                    StringBuilder execLine = new StringBuilder("exec -a ");
                    execLine.append(shellQuote(baseCommand)).append(" ").append(shellQuote(resolvedPath));
                    for (int i = 1; i < commandArgs.size(); i++) {
                        execLine.append(" ").append(shellQuote(commandArgs.get(i)));
                    }
                    shellCmd.add(execLine.toString());

                    ProcessBuilder pb = new ProcessBuilder(shellCmd);
                    pb.directory(resolveFile("."));

                    if (stdoutFile != null) {
                        File outFile = resolveFile(stdoutFile);
                        if (appendStdout) pb.redirectOutput(ProcessBuilder.Redirect.appendTo(outFile));
                        else pb.redirectOutput(ProcessBuilder.Redirect.to(outFile));
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    if (stderrFile != null) {
                        File errFile = resolveFile(stderrFile);
                        if (appendStderr) pb.redirectError(ProcessBuilder.Redirect.appendTo(errFile));
                        else pb.redirectError(ProcessBuilder.Redirect.to(errFile));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    Process process = pb.start();

                    if (runInBackground) {
                        int jobNumber = nextJobNumber();
                        String commandLine = String.join(" ", commandArgs) + " &";
                        BACKGROUND_JOBS.add(new Job(jobNumber, process, commandLine));
                        outStream.println("[" + jobNumber + "] " + process.pid());
                    } else {
                        process.waitFor();
                    }
                }
            }

        } finally {
            // Safe flushing and stream isolation cleanup
            if (outStream != originalOut) outStream.flush();
            if (errStream != originalErr) errStream.flush();
            
            if (outRedirectFile != null) outRedirectFile.close();
            if (errRedirectFile != null) errRedirectFile.close();
        }

        return false;
    }

    private static void handleEcho(List<String> args, PrintStream out) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < args.size(); i++) {
            sb.append(args.get(i));
            if (i < args.size() - 1) sb.append(" ");
        }
        out.println(sb.toString());
    }

    private static void handlePwd(PrintStream out) {
        out.println(System.getProperty("user.dir"));
    }

    /**
     * Lists background jobs, ordered by job number, in the format:
     *   [N]+  Running                 command &
     *   [N]+  Done                    command
     * Status is padded to 24 characters total. "Done" jobs omit the trailing '&'.
     * Any job found to have exited is displayed as "Done" and then removed from
     * the table (reaped), so it won't appear in subsequent calls.
     */
    private static void handleJobs(PrintStream out) {
        List<Job> finishedJobs = new ArrayList<>();
        List<String> markers = computeMarkers(BACKGROUND_JOBS);

        for (int i = 0; i < BACKGROUND_JOBS.size(); i++) {
            Job job = BACKGROUND_JOBS.get(i);
            boolean isRunning = job.process.isAlive();
            out.println(formatJobLine(job, markers.get(i), isRunning));
            if (!isRunning) finishedJobs.add(job);
        }

        BACKGROUND_JOBS.removeAll(finishedJobs);
    }

    /**
     * Automatic reaping done before every prompt. Unlike handleJobs, this only
     * prints a line for jobs that have just finished (newly detected as exited);
     * still-running jobs are left untouched and not printed. Reaped jobs are
     * removed from the table immediately after being shown once.
     */
    private static void reapFinishedJobs(PrintStream out) {
        if (BACKGROUND_JOBS.isEmpty()) return;

        List<Job> finishedJobs = new ArrayList<>();
        List<String> markers = computeMarkers(BACKGROUND_JOBS);

        for (int i = 0; i < BACKGROUND_JOBS.size(); i++) {
            Job job = BACKGROUND_JOBS.get(i);
            if (!job.process.isAlive()) {
                out.println(formatJobLine(job, markers.get(i), false));
                finishedJobs.add(job);
            }
        }

        BACKGROUND_JOBS.removeAll(finishedJobs);
    }

    /**
     * Computes the job number to assign to a newly started background job:
     * one more than the highest job number currently in the table, or 1 if
     * the table is empty. This allows numbers to be recycled once jobs finish
     * and are reaped, rather than growing indefinitely.
     */
    private static int nextJobNumber() {
        int maxJobNumber = 0;
        for (Job job : BACKGROUND_JOBS) {
            if (job.jobNumber > maxJobNumber) maxJobNumber = job.jobNumber;
        }
        return maxJobNumber + 1;
    }

    /**
     * Computes the '+'/'-'/' ' marker for each job in the given list, based on
     * position: the last entry is '+' (current), the second-to-last is '-'
     * (previous), all others get a single space.
     */
    private static List<String> computeMarkers(List<Job> jobs) {
        List<String> markers = new ArrayList<>();
        int currentIndex = jobs.size() - 1;
        int previousIndex = jobs.size() - 2;
        for (int i = 0; i < jobs.size(); i++) {
            if (i == currentIndex) markers.add("+");
            else if (i == previousIndex) markers.add("-");
            else markers.add(" ");
        }
        return markers;
    }

    /** Formats a single jobs-listing line for the given job, marker, and running state. */
    private static String formatJobLine(Job job, String marker, boolean isRunning) {
        String status = isRunning ? "Running" : "Done";
        String paddedStatus = String.format("%-24s", status);

        // "Done" entries omit the trailing " &" that "Running" entries include.
        String displayCommand = isRunning
            ? job.commandLine
            : job.commandLine.endsWith(" &")
                ? job.commandLine.substring(0, job.commandLine.length() - 2)
                : job.commandLine;

        return "[" + job.jobNumber + "]" + marker + "  " + paddedStatus + displayCommand;
    }

    private static void handleType(List<String> args, PrintStream out) {
        if (args.size() < 2) return;
        String targetCommand = args.get(1);

        if (BUILTINS.contains(targetCommand)) {
            out.println(targetCommand + " is a shell builtin");
            return;
        }

        String resolvedPath = findExecutableInPath(targetCommand);
        if (resolvedPath != null) {
            out.println(targetCommand + " is " + resolvedPath);
        } else {
            out.println(targetCommand + ": not found");
        }
    }

    private static void handleCd(List<String> args, PrintStream err) {
        String targetPath = "~";
        if (args.size() > 1) targetPath = args.get(1);

        if (targetPath.equals("~")) {
            targetPath = System.getenv("HOME");
            if (targetPath == null) targetPath = System.getProperty("user.home");
        }

        File directory = resolveFile(targetPath);
        if (directory.exists() && directory.isDirectory()) {
            try {
                System.setProperty("user.dir", directory.getCanonicalPath());
            } catch (IOException e) {
                System.setProperty("user.dir", directory.getAbsolutePath());
            }
        } else {
            err.println("cd: " + targetPath + ": No such file or directory");
        }
    }

    /**
     * Shared helper to check PATH directories sequentially for an existing, executable file binary.
     */
    private static String findExecutableInPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            String[] paths = pathEnv.split(File.pathSeparator);
            for (String path : paths) {
                File file = new File(path, command);
                // CRITICAL FIX: Ensure the binary target exists, is a file, AND has executable permissions
                if (file.exists() && file.isFile() && file.canExecute()) {
                    return file.getAbsolutePath();
                }
            }
        }
        return null;
    }

    /**
     * Safely single-quotes a string for use inside a `sh -c '...'` command line,
     * so that spaces/special characters in args don't get re-split or expanded by the shell.
     */
    private static String shellQuote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    private static File resolveFile(String path) {
        File file = new File(path);
        if (!file.isAbsolute()) {
            file = new File(System.getProperty("user.dir"), path);
        }
        try {
            return file.getCanonicalFile(); 
        } catch (IOException e) {
            return file.getAbsoluteFile();
        }
    }

    private static List<String> parseInput(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder currentToken = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inSingleQuotes) {
                if (c == '\'') inSingleQuotes = false;
                else currentToken.append(c);
            } else if (inDoubleQuotes) {
                if (c == '\\') {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);
                        if (next == '\\' || next == '"' || next == '$' || next == '`') {
                            currentToken.append(next);
                            i++; 
                        } else {
                            currentToken.append(c);
                        }
                    } else {
                        currentToken.append(c);
                    }
                } else if (c == '"') {
                    inDoubleQuotes = false;
                } else {
                    currentToken.append(c);
                }
            } else {
                if (c == '\\') {
                    if (i + 1 < input.length()) {
                        currentToken.append(input.charAt(i + 1));
                        i++;
                    } else {
                        currentToken.append(c);
                    }
                } else if (c == '\'') {
                    inSingleQuotes = true;
                } else if (c == '"') {
                    inDoubleQuotes = true;
                } else if (Character.isWhitespace(c)) {
                    if (currentToken.length() > 0) {
                        tokens.add(currentToken.toString());
                        currentToken.setLength(0);
                    }
                } else {
                    currentToken.append(c);
                }
            }
        }

        if (currentToken.length() > 0) tokens.add(currentToken.toString());
        return tokens;
    }
}