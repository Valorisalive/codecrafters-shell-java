import java.io.*;
import java.util.*;

public class Main {

    private static final Set<String> BUILTINS =
            Set.of("echo", "exit", "type", "pwd");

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

            String[] parts = input.trim().split("\\s+");
            String command = parts[0];

            // exit builtin
            if (command.equals("exit")) {
                break;
            }

            // echo builtin
            if (command.equals("echo")) {
                if (parts.length == 1) {
                    System.out.println();
                } else {
                    System.out.println(input.substring(input.indexOf("echo") + 5));
                }
                continue;
            }

            // pwd builtin
            if (command.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
                continue;
            }

            // type builtin
            if (command.equals("type")) {
                if (parts.length < 2) {
                    continue;
                }

                String target = parts[1];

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

            // external command
            String executable = findExecutable(command);

            if (executable != null) {
                Process process = new ProcessBuilder(parts)
                        .inheritIO()
                        .start();

                process.waitFor();
            } else {
                System.out.println(command + ": command not found");
            }
        }
    }
}