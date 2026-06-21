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
            } else {
                current.append(ch);
            }
        }

        if (current.length() > 0) {
            args.add(current.toString());
        }

        return args;
    }

    public static void main(String[] args) throws Exception {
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

            // exit builtin
            if (command.equals("exit")) {
                break;
            }

            // echo builtin
            if (command.equals("echo")) {
                if (parts.size() == 1) {
                    System.out.println();
                } else {
                    System.out.println(
                            String.join(" ", parts.subList(1, parts.size())));
                }
                continue;
            }

            // pwd builtin
            if (command.equals("pwd")) {
                System.out.println(currentDirectory.getCanonicalPath());
                continue;
            }

            // cd builtin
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

            // type builtin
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

            // external commands
            String executable = findExecutable(command);

            if (executable != null) {
                List<String> processArgs = new ArrayList<>();
                processArgs.add(executable);
                processArgs.addAll(parts.subList(1, parts.size()));

                Process process = new ProcessBuilder(processArgs)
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