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
    private static final List<String> BUILTINS = Arrays.asList("exit", "echo", "type", "cd", "pwd");

    public static void main(String[] args) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));

        while (true) {
            System.out.print("$ ");
            String input = reader.readLine();
            if (input == null) {
                break;
            }
            if (input.trim().isEmpty()) {
                continue;
            }
            if (input.equals("exit 0")) {
                break;
            }

            try {
                handleCommand(input);
            } catch (Exception e) {
                System.err.println("Error executing command: " + e.getMessage());
            }
        }
    }

    private static void handleCommand(String input) throws Exception {
        List<String> rawTokens = parseInput(input.trim());
        
        List<String> commandArgs = new ArrayList<>();
        String stdoutFile = null;
        String stderrFile = null;
        boolean appendStdout = false;

        // Parse tokens to support >, 1>, >>, 1>>, and 2>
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
                    appendStdout = true; // Crucial for append mode
                }
            } else if (token.equals("2>")) {
                if (i + 1 < rawTokens.size()) {
                    stderrFile = rawTokens.get(++i);
                }
            } else {
                commandArgs.add(token);
            }
        }

        if (commandArgs.isEmpty()) return;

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
                // FileOutputStream constructor handles 'appendStdout' boolean flag perfectly
                outRedirectFile = new FileOutputStream(outFile, appendStdout);
                outStream = new PrintStream(outRedirectFile);
            }
            if (stderrFile != null) {
                File errFile = resolveFile(stderrFile);
                if (errFile.getParentFile() != null) errFile.getParentFile().mkdirs();
                errRedirectFile = new FileOutputStream(errFile, false); 
                errStream = new PrintStream(errRedirectFile);
            }

            // --- Command Execution Routing ---
            if (BUILTINS.contains(baseCommand)) {
                if (baseCommand.equals("cd")) {
                    handleCd(commandArgs, errStream);
                } else if (baseCommand.equals("type")) {
                    handleType(commandArgs, outStream);
                } else if (baseCommand.equals("echo")) {
                    handleEcho(commandArgs, outStream);
                } else if (baseCommand.equals("pwd")) {
                    handlePwd(outStream);
                }
            } else {
                // External program process fork
                ProcessBuilder pb = new ProcessBuilder(commandArgs);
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
                    pb.redirectError(ProcessBuilder.Redirect.to(errFile));
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                }

                Process process = pb.start();
                process.waitFor();
            }

        } finally {
            // Safe flushing and stream isolation cleanup
            if (outStream != originalOut) outStream.flush();
            if (errStream != originalErr) errStream.flush();
            
            if (outRedirectFile != null) outRedirectFile.close();
            if (errRedirectFile != null) errRedirectFile.close();
        }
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

    private static void handleType(List<String> args, PrintStream out) {
        if (args.size() < 2) return;
        String targetCommand = args.get(1);

        if (BUILTINS.contains(targetCommand)) {
            out.println(targetCommand + " is a shell builtin");
            return;
        }

        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            String[] paths = pathEnv.split(File.pathSeparator);
            for (String path : paths) {
                File file = new File(path, targetCommand);
                if (file.exists() && file.isFile()) {
                    out.println(targetCommand + " is " + file.getAbsolutePath());
                    return;
                }
            }
        }
        out.println(targetCommand + ": not found");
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