import java.io.*;
import java.util.*;

public class Main {

    private static final Set<String> BUILTINS =
            Set.of("echo", "exit", "type", "pwd", "cd");

    private static File currentDirectory =
            new File(System.getProperty("user.dir"));

    private static String findExecutable(String command) {
        String path = System.getenv("PATH");

        if (path == null) {
            return null;
        }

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
        StringBuilder current = new StringBuilder();

        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (inSingleQuotes) {
                if (ch == '\'') {
                    inSingleQuotes = false;
                } else {
                    current.append(ch);
                }
                continue;
            }

            if (inDoubleQuotes) {
                if (ch == '"') {
                    inDoubleQuotes = false;
                    continue;
                }

                if (ch == '\\' && i + 1 < input.length()) {
                    char next = input.charAt(i + 1);

                    if (next == '"' || next == '\\') {
                        current.append(next);
                        i++;
                        continue;
                    }

                    current.append('\\');
                    continue;
                }

                current.append(ch);
                continue;
            }

            if (ch == '\\') {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
                continue;
            }

            if (ch == '\'') {
                inSingleQuotes = true;
                continue;
            }

            if (ch == '"') {
                inDoubleQuotes = true;
                continue;
            }

            if (Character.isWhitespace(ch)) {
                if (current.length() > 0) {
                    args.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }

            current.append(ch);
        }

        if (current.length() > 0) {
            args.add(current.toString());
        }

        return args;
    }

    public static void main(String[] args)
            throws IOException, InterruptedException {

        BufferedReader reader =
                new BufferedReader(new InputStreamReader(System.in));

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String input = reader.readLine();

            if (input == null) {
                break;
            }

            if (input.trim().isEmpty()) {
                continue;
            }

            List<String> parts = parseCommand(input);

            if (parts.isEmpty()) {
                continue;
            }

            String redirectFile = null;

            for (int i = 0; i < parts.size() - 1; i++) {
                String token = parts.get(i);

                if (token.equals(">") || token.equals("1>")) {
                    redirectFile = parts.get(i + 1);
                    parts = new ArrayList<>(parts.subList(0, i));
                    break;
                }
            }

            if (parts.isEmpty()) {
                continue;
            }

            String command = parts.get(0);

            if (command.equals("exit")) {
                break;
            }

            if (command.equals("echo")) {
                String output = "";

                if (parts.size() > 1) {
                    output = String.join(" ", parts.subList(1, parts.size()));
                }

                if (redirectFile != null) {
                    try (PrintWriter writer = new PrintWriter(
                            new FileWriter(redirectFile, false))) {
                        writer.println(output);
                    }
                } else {
                    System.out.println(output);
                }

                continue;
            }

            if (command.equals("pwd")) {
                String output = currentDirectory.getCanonicalPath();

                if (redirectFile != null) {
                    try (PrintWriter writer = new PrintWriter(
                            new FileWriter(redirectFile, false))) {
                        writer.println(output);
                    }
                } else {
                    System.out.println(output);
                }

                continue;
            }

            if (command.equals("cd")) {
                if (parts.size() < 2) {
                    continue;
                }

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
                    System.out.println(
                            "cd: " + target + ": No such file or directory");
                }

                continue;
            }

            if (command.equals("type")) {
                if (parts.size() < 2) {
                    continue;
                }

                String target = parts.get(1);
                String output;

                if (BUILTINS.contains(target)) {
                    output = target + " is a shell builtin";
                } else {
                    String executable = findExecutable(target);

                    if (executable != null) {
                        output = target + " is " + executable;
                    } else {
                        output = target + ": not found";
                    }
                }

                if (redirectFile != null) {
                    try (PrintWriter writer = new PrintWriter(
                            new FileWriter(redirectFile, false))) {
                        writer.println(output);
                    }
                } else {
                    System.out.println(output);
                }

                continue;
            }

            String executable = findExecutable(command);

            if (executable != null) {
                List<String> processArgs = new ArrayList<>();
                processArgs.add(command);
                processArgs.addAll(parts.subList(1, parts.size()));

                ProcessBuilder pb = new ProcessBuilder(processArgs);
                pb.directory(currentDirectory);
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                if (redirectFile != null) {
                    pb.redirectOutput(new File(redirectFile));
                } else {
                    pb.inheritIO();
                }

                Process process = pb.start();
                process.waitFor();
            } else {
                System.out.println(command + ": command not found");
            }
        }
    }
}