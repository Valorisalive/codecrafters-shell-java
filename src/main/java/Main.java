import java.io.*;
import java.util.*;

public class Main {

    private static final Set<String> BUILTINS =
            Set.of("echo", "exit", "type");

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

            input = input.trim();

            if (input.isEmpty()) {
                continue;
            }

            String[] parts = input.split("\\s+");
            String command = parts[0];

            // exit builtin
            if (command.equals("exit")) {
                break;
            }

            // echo builtin
            if (command.equals("echo")) {
                if (parts.length > 1) {
                    System.out.println(input.substring(5));
                } else {
                    System.out.println();
                }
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
                List<String> cmd = new ArrayList<>();
                cmd.add(executable);

                for (int i = 1; i < parts.length; i++) {
                    cmd.add(parts[i]);
                }

                Process process = new ProcessBuilder(cmd)
                        .inheritIO()
                        .start();

                process.waitFor();
            } else {
                System.out.println(command + ": command not found");
            }
        }
    }
}
