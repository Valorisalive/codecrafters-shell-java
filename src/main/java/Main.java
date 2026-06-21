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

    // --------- TOKENIZER ----------
    private static List<String> parse(String input) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        boolean inS = false;
        boolean inD = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inS) {
                if (c == '\'') inS = false;
                else cur.append(c);
                continue;
            }

            if (inD) {
                if (c == '"') {
                    inD = false;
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
                inS = true;
                continue;
            }

            if (c == '"') {
                inD = true;
                continue;
            }

            if (Character.isWhitespace(c)) {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
                continue;
            }

            cur.append(c);
        }

        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    // --------- REDIRECTION ----------
    static class Redir {
        String outFile = null;
        String errFile = null;
        boolean append = false;
        List<String> cmd = new ArrayList<>();
    }

    private static Redir parseRedir(List<String> parts) {
        Redir r = new Redir();

        for (int i = 0; i < parts.size(); i++) {
            String t = parts.get(i);

            if ((t.equals(">") || t.equals("1>")) && i + 1 < parts.size()) {
                r.outFile = parts.get(++i);
                r.append = false;
            } else if ((t.equals(">>") || t.equals("1>>")) && i + 1 < parts.size()) {
                r.outFile = parts.get(++i);
                r.append = true;
            } else if (t.equals("2>") && i + 1 < parts.size()) {
                r.errFile = parts.get(++i);
            } else {
                r.cmd.add(t);
            }
        }

        return r;
    }

    private static void writeFile(String file, String content, boolean append) throws IOException {
        try (FileWriter fw = new FileWriter(file, append)) {
            fw.write(content);
            fw.write("\n");
        }
    }

    // --------- MAIN ----------
    public static void main(String[] args) throws Exception {

        BufferedReader br =
                new BufferedReader(new InputStreamReader(System.in));

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String line = br.readLine();
            if (line == null) break;
            if (line.trim().isEmpty()) continue;

            List<String> tokens = parse(line);
            if (tokens.isEmpty()) continue;

            Redir r = parseRedir(tokens);
            List<String> cmd = r.cmd;

            if (cmd.isEmpty()) continue;

            String command = cmd.get(0);

            if (command.equals("exit")) break;

            String stdout = null;
            String stderr = null;

            // -------- BUILTINS ----------
            if (command.equals("echo")) {
                stdout = cmd.size() > 1
                        ? String.join(" ", cmd.subList(1, cmd.size()))
                        : "";
            }

            else if (command.equals("pwd")) {
                stdout = currentDirectory.getCanonicalPath();
            }

            else if (command.equals("type")) {
                if (cmd.size() > 1) {
                    String t = cmd.get(1);
                    if (BUILTINS.contains(t)) {
                        stdout = t + " is a shell builtin";
                    } else {
                        String ex = findExecutable(t);
                        stdout = (ex != null)
                                ? t + " is " + ex
                                : t + ": not found";
                    }
                }
            }

            else if (command.equals("cd")) {
                if (cmd.size() > 1) {
                    String target = cmd.get(1);
                    File dir;

                    if (target.equals("~")) {
                        dir = new File(System.getenv("HOME"));
                    } else if (target.startsWith("/")) {
                        dir = new File(target);
                    } else {
                        dir = new File(currentDirectory, target);
                    }

                    if (dir.exists() && dir.isDirectory()) {
                        currentDirectory = dir.getCanonicalFile();
                    } else {
                        stderr = "cd: " + target + ": No such file or directory";
                    }
                }
            }

            // -------- EXTERNAL COMMAND ----------
            else {
                String exe = findExecutable(command);

                if (exe == null) {
                    stderr = command + ": command not found";
                } else {

                    List<String> proc = new ArrayList<>();
                    proc.add(command);
                    proc.addAll(cmd.subList(1, cmd.size()));

                    ProcessBuilder pb = new ProcessBuilder(proc);
                    pb.directory(currentDirectory);

                    if (r.outFile != null) {
                        pb.redirectOutput(r.append
                                ? ProcessBuilder.Redirect.appendTo(new File(r.outFile))
                                : new File(r.outFile));
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    if (r.errFile != null) {
                        pb.redirectError(new File(r.errFile));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    Process p = pb.start();
                    p.waitFor();
                    continue;
                }
            }

            // -------- OUTPUT HANDLING ----------
            if (stdout != null) {
                if (r.outFile != null) {
                    writeFile(r.outFile, stdout, r.append);
                } else {
                    System.out.println(stdout);
                }
            }

            if (stderr != null) {
                if (r.errFile != null) {
                    writeFile(r.errFile, stderr, false);
                } else {
                    System.out.println(stderr);
                }
            }

            // ensure stderr file exists if used (even empty)
            if (r.errFile != null) {
                File f = new File(r.errFile);
                if (!f.exists()) f.createNewFile();
            }
        }
    }
}