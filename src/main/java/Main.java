import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String command = scanner.nextLine().trim();

            if (command.isEmpty()) {
                continue;
            }

            List<String> tokens = parseArguments(command);
            if (tokens.isEmpty()) {
                continue;
            }
            String baseCmd = tokens.get(0);

            if (baseCmd.equals("exit")) {
                break;
            } else if (baseCmd.equals("echo")) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < tokens.size(); i++) {
                    sb.append(tokens.get(i));
                    if (i < tokens.size() - 1) {
                        sb.append(" ");
                    }
                }
                System.out.println(sb.toString());
            } else if (baseCmd.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            } else if (baseCmd.equals("cd")) {
                if (tokens.size() < 2) {
                    continue;
                }
                String path = tokens.get(1);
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
                if (tokens.size() < 2) {
                    System.out.println("type: missing operand");
                    continue;
                }
                String arg = tokens.get(1);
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
                if (baseCmd.equals("echo") || baseCmd.equals("exit") || baseCmd.equals("type") || baseCmd.equals("pwd") || baseCmd.equals("cd")) {
                    continue;
                }

                String pathEnv = System.getenv("PATH");
                boolean executed = false;
                if (pathEnv != null) {
                    String[] directories = pathEnv.split(File.pathSeparator);
                    for (String dir : directories) {
                        File file = new File(dir, baseCmd);
                        if (file.exists() && file.canExecute()) {
                            List<String> fullCommand = new ArrayList<>();
                            fullCommand.add(baseCmd);
                            for (int i = 1; i < tokens.size(); i++) {
                                fullCommand.add(tokens.get(i));
                            }

                            ProcessBuilder pb = new ProcessBuilder(fullCommand);
                            pb.directory(new File(System.getProperty("user.dir")));
                            pb.inheritIO();
                            Process process = pb.start();
                            process.waitFor();

                            executed = true;
                            break;
                        }
                    }
                }
                if (!executed) {
                    System.out.println(baseCmd + ": command not found");
                }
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
                    if (next == '"' || next == '\\' || next == '$' || next == '`' || next == '\n') {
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