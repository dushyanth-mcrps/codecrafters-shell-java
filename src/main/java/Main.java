import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            if (!scanner.hasNextLine()) {
                break;
            }
            String command = scanner.nextLine().trim();

            if (command.isEmpty()) {
                continue;
            }

            List<String> tokens = parseArguments(command);
            if (tokens.isEmpty()) {
                continue;
            }

            int redirectIndex = -1;
            String redirectFile = null;
            boolean appendMode = false;

            for (int i = 0; i < tokens.size(); i++) {
                String token = tokens.get(i);
                if (token.equals(">") || token.equals("1>")) {
                    redirectIndex = i;
                    appendMode = false;
                    break;
                } else if (token.equals(">>") || token.equals("1>>")) {
                    redirectIndex = i;
                    appendMode = true;
                    break;
                }
            }

            List<String> cmdTokens;
            if (redirectIndex != -1) {
                if (redirectIndex + 1 < tokens.size()) {
                    redirectFile = tokens.get(redirectIndex + 1);
                }
                cmdTokens = tokens.subList(0, redirectIndex);
            } else {
                cmdTokens = tokens;
            }

            if (cmdTokens.isEmpty()) {
                continue;
            }
            String baseCmd = cmdTokens.get(0);

            java.io.PrintStream originalOut = System.out;
            FileOutputStream fos = null;

            if (redirectFile != null) {
                try {
                    File file = new File(redirectFile);
                    if (!file.isAbsolute()) {
                        file = new File(System.getProperty("user.dir"), redirectFile);
                    }
                    File parent = file.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    fos = new FileOutputStream(file, appendMode);
                    System.setOut(new java.io.PrintStream(fos));
                } catch (IOException e) {
                    System.err.println(baseCmd + ": " + redirectFile + ": No such file or directory");
                    continue;
                }
            }

            try {
                if (baseCmd.equals("exit")) {
                    if (fos != null) fos.close();
                    break;
                } else if (baseCmd.equals("echo")) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 1; i < cmdTokens.size(); i++) {
                        sb.append(cmdTokens.get(i));
                        if (i < cmdTokens.size() - 1) {
                            sb.append(" ");
                        }
                    }
                    System.out.println(sb.toString());
                } else if (baseCmd.equals("pwd")) {
                    System.out.println(System.getProperty("user.dir"));
                } else if (baseCmd.equals("cd")) {
                    if (cmdTokens.size() < 2) {
                        continue;
                    }
                    String path = cmdTokens.get(1);
                    File targetDir;

                    if (path.equals("~")) {
                        String homeEnv = System.getenv("HOME");
                        if (homeEnv != null) {
                            targetDir = new File(homeEnv);
                        } else {
                            targetDir = new File(System.getProperty("user.home"));
                        }
                    } else if (path.startsWith("/")) {
                        targetDir = new File(path);
                    } else {
                        File currentDir = new File(System.getProperty("user.dir"));
                        targetDir = new File(currentDir, path);
                    }

                    try {
                        File canonicalDir = targetDir.getCanonicalFile();
                        if (canonicalDir.exists() && canonicalDir.isDirectory()) {
                            System.setProperty("user.dir", canonicalDir.getAbsolutePath());
                        } else {
                            System.out.println("cd: " + path + ": No such file or directory");
                        }
                    } catch (Exception e) {
                        System.out.println("cd: " + path + ": No such file or directory");
                    }
                } else if (baseCmd.equals("type")) {
                    if (cmdTokens.size() < 2) {
                        System.out.println("type: missing operand");
                        continue;
                    }
                    String arg = cmdTokens.get(1);
                    if (arg.equals("echo") || arg.equals("exit") || arg.equals("type") || arg.equals("pwd") || arg.equals("cd")) {
                        System.out.println(arg + " is a shell builtin");
                    } else {
                        String pathEnv = System.getenv("PATH");
                        boolean found = false;
                        if (pathEnv != null) {
                            String[] directories = pathEnv.split(File.pathSeparator);
                            for (String dir : directories) {
                                File file = new File(dir, arg);
                                if (file.exists() && file.canExecute()) {
                                    System.out.println(arg + " is " + file.getPath());
                                    found = true;
                                    break;
                                }
                            }
                        }
                        if (!found) {
                            System.out.println(arg + ": not found");
                        }
                    }
                } else {
                    String pathEnv = System.getenv("PATH");
                    boolean executed = false;
                    if (pathEnv != null) {
                        String[] directories = pathEnv.split(File.pathSeparator);
                        for (String dir : directories) {
                            File file = new File(dir, baseCmd);
                            if (file.exists() && file.canExecute()) {
                                List<String> fullCommand = new ArrayList<>();
                                for (int i = 0; i < cmdTokens.size(); i++) {
                                    fullCommand.add(cmdTokens.get(i));
                                }

                                ProcessBuilder pb = new ProcessBuilder(fullCommand);
                                pb.directory(new File(System.getProperty("user.dir")));
                                
                                if (redirectFile != null) {
                                    File outputFile = new File(redirectFile);
                                    if (!outputFile.isAbsolute()) {
                                        outputFile = new File(System.getProperty("user.dir"), redirectFile);
                                    }
                                    if (appendMode) {
                                        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(outputFile));
                                    } else {
                                        pb.redirectOutput(ProcessBuilder.Redirect.to(outputFile));
                                    }
                                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                                } else {
                                    pb.inheritIO();
                                }

                                try {
                                    Process process = pb.start();
                                    process.waitFor();
                                } catch (IOException e) {
                                    System.out.println(baseCmd + ": " + redirectFile + ": No such file or directory");
                                }

                                executed = true;
                                break;
                            }
                        }
                    }
                    if (!executed) {
                        System.out.println(baseCmd + ": command not found");
                    }
                }
            } finally {
                if (fos != null) {
                    fos.close();
                }
                System.setOut(originalOut);
            }
        }
    }

    private static List<String> parseArguments(String command) {
        List<String> tokens = new ArrayList<>();
        StringBuilder currentToken = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean insideWord = false;

        for (int i = 0; i < command.length(); i++) {
            char c = command.charAt(i);

            if (inSingleQuotes) {
                if (c == '\'') {
                    inSingleQuotes = false;
                } else {
                    currentToken.append(c);
                }
            } else if (inDoubleQuotes) {
                if (c == '"') {
                    inDoubleQuotes = false;
                } else if (c == '\\' && i + 1 < command.length()) {
                    char next = command.charAt(i + 1);
                    if (next == '"' || next == '\\' || next == '$' || next == '`') {
                        currentToken.append(next);
                        i++;
                    } else {
                        currentToken.append(c);
                    }
                } else {
                    currentToken.append(c);
                }
            } else {
                if (c == '\'') {
                    inSingleQuotes = true;
                    insideWord = true;
                } else if (c == '"') {
                    inDoubleQuotes = true;
                    insideWord = true;
                } else if (Character.isWhitespace(c)) {
                    if (insideWord) {
                        tokens.add(currentToken.toString());
                        currentToken.setLength(0);
                        insideWord = false;
                    }
                } else if (c == '\\' && i + 1 < command.length()) {
                    currentToken.append(command.charAt(i + 1));
                    i++;
                    insideWord = true;
                } else {
                    currentToken.append(c);
                    insideWord = true;
                }
            }
        }

        if (insideWord || inSingleQuotes || inDoubleQuotes) {
            tokens.add(currentToken.toString());
        }

        return tokens;
    }
}