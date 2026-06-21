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

            if (ch == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
                continue;
            }

            if (ch == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                continue;
            }

            if (ch == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                continue;
            }

            if (!inSingleQuotes && !inDoubleQuotes && Character.isWhitespace(ch)) {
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

            String command = parts.get(0);

            if (command.equals("exit")) {
                break;
            }

            if (command.equals("echo")) {
                if (parts.size() > 1) {
                    System.out.println(
                            String.join(" ", parts.subList(1, parts.size())));
                } else {
                    System.out.println();
                }
                continue;
            }

            if (command.equals("pwd")) {
                System.out.println(currentDirectory.getCanonicalPath());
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

                if (BUILTINS.contains(target)) {
                    System.out.println(target + " is a shell builtin");
                } else {
                    String executable = findExecutable(target);

                    if (executable != null) {
                        System.out.println(target + " is " + executable);
                    } else {
                        System.out.println(target + ": not found");
                    }
                }

                continue;
            }

            String executable = findExecutable(command);

            if (executable != null) {
                Process process = new ProcessBuilder(parts)
                        .directory(currentDirectory)
                        .inheritIO()
                        .start();

                process.waitFor();
            } else {
                System.out.println(command + ": command not found");
            }
        }
    }
}