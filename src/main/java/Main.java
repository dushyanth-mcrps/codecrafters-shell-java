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

            String[] tokens = command.split("\\s+");
            String baseCmd = tokens[0];

            if (baseCmd.equals("exit")) {
                break;
            } else if (baseCmd.equals("echo")) {
                if (command.startsWith("echo ")) {
                    System.out.println(command.substring(5));
                } else {
                    System.out.println();
                }
            } else if (baseCmd.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            } else if (baseCmd.equals("cd")) {
                if (tokens.length < 2) {
                    continue;
                }
                String path = tokens[1];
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
                if (tokens.length < 2) {
                    System.out.println("type: missing operand");
                    continue;
                }
                String arg = tokens[1];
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
                            for (int i = 1; i < tokens.length; i++) {
                                fullCommand.add(tokens[i]);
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
                    System.out.println(command + ": command not found");
                }
            }
        }
    }
}