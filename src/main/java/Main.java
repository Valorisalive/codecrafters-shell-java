import java.io.*;
import java.util.*;

public class Main {

    private static final Set<String> BUILTINS =
            Set.of("echo", "exit", "type", "pwd", "cd");

    private static File currentDirectory =
            new File(System.getProperty("user.dir"));

    private static String findExecutable(String command) {
        String path = System.getenv("PATH");
        if (path == null) return null;

        for (String dir : path.split(":")) {
            File file = new File(dir, command);
            if (file.exists() && file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }
        return null;
    }

    private static List<String> parseCommand(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        boolean inSingle = false;
        boolean inDouble = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inSingle) {
                if (c == '\'') inSingle = false;
                else cur.append(c);
                continue;
            }

            if (inDouble) {
                if (c == '"') {
                    inDouble = false;
                    continue;
                }

                if (c == '\\' && i + 1 < input.length()) {
                    char n = input.charAt(i + 1);
                    if (n == '"' || n == '\\') {
                        cur.append(n);
                        i++;
                        continue;
                    }
                    cur.append('\\');
                    continue;
                }

                cur.append(c);
                continue;
            }

            if (c == '\\') {
                if (i + 1 < input.length()) {
                    cur.append(input.charAt(i + 1));
                    i++;
                }
                continue;
            }

            if (c == '\'') {
                inSingle = true;
                continue;
            }

            if (c == '"') {
                inDouble = true;
                continue;
            }

            if (Character.isWhitespace(c)) {
                if (cur.length() > 0) {
                    args.add(cur.toString());
                    cur.setLength(0);
                }
                continue;
            }

            cur.append(c);
        }

        if (cur.length() > 0) args.add(cur.toString());
        return args;
    }

    private static class Redirection {
        String stdoutFile;
        String stderrFile;
        boolean appendStdout;
    }

    private static Redirection parseRedirection(List<String> parts) {
        Redirection r = new Redirection();
        List<String> cmd = new ArrayList<>();

        for (int i = 0; i < parts.size(); i++) {
            String t = parts.get(i);

            if ((t.equals(">") || t.equals("1>")) && i + 1 < parts.size()) {
                r.stdoutFile = parts.get(++i);
                r.appendStdout = false;
            } else if ((t.equals(">>") || t.equals("1>>")) && i + 1 < parts.size()) {
                r.stdoutFile = parts.get(++i);
                r.appendStdout = true;
            } else if (t.equals("2>") && i + 1 < parts.size()) {
                r.stderrFile = parts.get(++i);
            } else {
                cmd.add(t);
            }
        }

        try {
            r.cmd = cmd;
        } catch (Exception ignored) {}
        return r;
    }

    public static void main(String[] args) throws Exception {
        BufferedReader br =
                new BufferedReader(new InputStreamReader(System.in));

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String line = br.readLine();
            if (line == null) break;
            if (line.trim().isEmpty()) continue;

            List<String> parts = parseCommand(line);
            if (parts.isEmpty()) continue;

            Redirection r = parseRedirection(parts);
            parts = r.cmd;

            if (parts.isEmpty()) continue;

            String cmd = parts.get(0);

            if (cmd.equals("exit")) break;

            String stdout = null;
            String stderr = null;

            if (cmd.equals("echo")) {
                stdout = parts.size() > 1
                        ? String.join(" ", parts.subList(1, parts.size()))
                        : "";
            } else if (cmd.equals("pwd")) {
                stdout = currentDirectory.getCanonicalPath();
            } else if (cmd.equals("type")) {
                if (parts.size() > 1) {
                    String t = parts.get(1);
                    if (BUILTINS.contains(t)) {
                        stdout = t + " is a shell builtin";
                    } else {
                        String ex = findExecutable(t);
                        stdout = (ex != null)
                                ? t + " is " + ex
                                : t + ": not found";
                    }
                }
            } else if (cmd.equals("cd")) {
                if (parts.size() > 1) {
                    String target = parts.get(1);
                    File newDir;

                    if (target.equals("~")) {
                        newDir = new File(System.getenv("HOME"));
                    } else if (target.startsWith("/")) {
                        newDir = new File(target);
                    } else {
                        newDir = new File(currentDirectory, target);
                    }

                    if (newDir.exists() && newDir.isDirectory()) {
                        currentDirectory = newDir.getCanonicalFile();
                    } else {
                        stderr = "cd: " + target + ": No such file or directory";
                    }
                }
            } else if (BUILTINS.contains(cmd)) {
                stdout = cmd + " is a shell builtin";
            } else {
                String exe = findExecutable(cmd);

                if (exe == null) {
                    stderr = cmd + ": command not found";
                } else {
                    List<String> procArgs = new ArrayList<>();
                    procArgs.add(cmd);
                    procArgs.addAll(parts.subList(1, parts.size()));

                    ProcessBuilder pb = new ProcessBuilder(procArgs);
                    pb.directory(currentDirectory);

                    if (r.stdoutFile != null) {
                        pb.redirectOutput(r.appendStdout
                                ? ProcessBuilder.Redirect.appendTo(new File(r.stdoutFile))
                                : new File(r.stdoutFile));
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    if (r.stderrFile != null) {
                        pb.redirectError(new File(r.stderrFile));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    Process p = pb.start();
                    p.waitFor();
                    continue;
                }
            }

            if (stdout != null) {
                if (r.stdoutFile != null) {
                    try (FileWriter fw = new FileWriter(r.stdoutFile, r.appendStdout)) {
                        fw.write(stdout);
                        fw.write("\n");
                    }
                } else {
                    System.out.println(stdout);
                }
            }

            if (stderr != null) {
                if (r.stderrFile != null) {
                    new File(r.stderrFile).createNewFile();
                    try (FileWriter fw = new FileWriter(r.stderrFile)) {
                        fw.write(stderr);
                        fw.write("\n");
                    }
                } else {
                    System.out.println(stderr);
                }
            }

            // IMPORTANT: ensure stderr file exists even if empty
            if (r.stderrFile != null) {
                File f = new File(r.stderrFile);
                if (!f.exists()) f.createNewFile();
            }
        }
    }
}