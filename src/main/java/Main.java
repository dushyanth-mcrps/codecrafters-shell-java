import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    static class Job {
        int jobNumber;
        long pid;
        String command;
        Process process;
        boolean reported = false; // true once shown as Done

        Job(int jobNumber, long pid, String command, Process process) {
            this.jobNumber = jobNumber;
            this.pid = pid;
            this.command = command;
            this.process = process;
        }

        boolean isRunning() {
            return process.isAlive();
        }
    }

    static List<Job> backgroundJobs = new ArrayList<>();

    static void reapJobs() {
        // Remove already-reported Done jobs
        backgroundJobs.removeIf(j -> j.reported);
        // Brief wait to allow recently-exited processes to register
        try {
            Thread.sleep(50);
        } catch (InterruptedException ignored) {
        }
        // Collect indices of newly-done jobs
        int size = backgroundJobs.size();
        // Determine effective marker based on full remaining list size
        for (int ji = 0; ji < size; ji++) {
            Job job = backgroundJobs.get(ji);
            if (!job.isRunning() && !job.reported) {
                String marker;
                if (ji == size - 1) {
                    marker = "+";
                } else if (ji == size - 2) {
                    marker = "-";
                } else {
                    marker = " ";
                }
                String paddedStatus = String.format("%-24s", "Done");
                String cmdDisplay = job.command.replaceAll("\s*&\s*$", "").trim();
                System.out.println("[" + job.jobNumber + "]" + marker + " " + paddedStatus + cmdDisplay);
                job.reported = true;
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            reapJobs();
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

            boolean backgroundJob = false;
            if (!tokens.isEmpty() && tokens.get(tokens.size() - 1).equals("&")) {
                backgroundJob = true;
                tokens.remove(tokens.size() - 1);
                if (tokens.isEmpty()) {
                    continue;
                }
            }

            // Check for pipeline (| operator) - handle separately
            int pipeIndex = -1;
            for (int i = 0; i < tokens.size(); i++) {
                if (tokens.get(i).equals("|")) {
                    pipeIndex = i;
                    break;
                }
            }

            if (pipeIndex != -1) {
                // Pipeline: split into left and right commands
                List<String> leftTokens = new ArrayList<>(tokens.subList(0, pipeIndex));
                List<String> rightTokens = new ArrayList<>(tokens.subList(pipeIndex + 1, tokens.size()));
                if (!leftTokens.isEmpty() && !rightTokens.isEmpty()) {
                    try {
                        ProcessBuilder pb1 = buildProcessForPipeline(leftTokens);
                        ProcessBuilder pb2 = buildProcessForPipeline(rightTokens);
                        if (pb1 != null && pb2 != null) {
                            pb2.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                            pb2.redirectError(ProcessBuilder.Redirect.INHERIT);
                            List<Process> pipeline = ProcessBuilder.startPipeline(List.of(pb1, pb2));
                            // Wait for last process to finish
                            pipeline.get(pipeline.size() - 1).waitFor();
                        }
                    } catch (Exception e) {
                        System.err.println("Pipeline error: " + e.getMessage());
                    }
                }
                continue;
            }

            int redirectStdoutIndex = -1;
            int redirectStderrIndex = -1;
            String stdoutFile = null;
            String stderrFile = null;
            boolean stdoutAppend = false;
            boolean stderrAppend = false;

            for (int i = 0; i < tokens.size(); i++) {
                String token = tokens.get(i);
                if (token.equals(">") || token.equals("1>")) {
                    redirectStdoutIndex = i;
                    stdoutAppend = false;
                    break;
                } else if (token.equals(">>") || token.equals("1>>")) {
                    redirectStdoutIndex = i;
                    stdoutAppend = true;
                    break;
                } else if (token.equals("2>")) {
                    redirectStderrIndex = i;
                    stderrAppend = false;
                    break;
                } else if (token.equals("2>>")) {
                    redirectStderrIndex = i;
                    stderrAppend = true;
                    break;
                }
            }

            List<String> cmdTokens;
            if (redirectStdoutIndex != -1) {
                if (redirectStdoutIndex + 1 < tokens.size()) {
                    stdoutFile = tokens.get(redirectStdoutIndex + 1);
                }
                cmdTokens = tokens.subList(0, redirectStdoutIndex);
            } else if (redirectStderrIndex != -1) {
                if (redirectStderrIndex + 1 < tokens.size()) {
                    stderrFile = tokens.get(redirectStderrIndex + 1);
                }
                cmdTokens = tokens.subList(0, redirectStderrIndex);
            } else {
                cmdTokens = tokens;
            }

            if (cmdTokens.isEmpty()) {
                continue;
            }
            String baseCmd = cmdTokens.get(0);

            PrintStream originalOut = System.out;
            PrintStream originalErr = System.err;
            FileOutputStream outFos = null;
            FileOutputStream errFos = null;

            if (stdoutFile != null) {
                try {
                    File file = new File(stdoutFile);
                    if (!file.isAbsolute()) {
                        file = new File(System.getProperty("user.dir"), stdoutFile);
                    }
                    File parent = file.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    outFos = new FileOutputStream(file, stdoutAppend);
                    System.setOut(new PrintStream(outFos));
                } catch (IOException e) {
                    System.err.println(baseCmd + ": " + stdoutFile + ": No such file or directory");
                    continue;
                }
            }

            if (stderrFile != null) {
                try {
                    File file = new File(stderrFile);
                    if (!file.isAbsolute()) {
                        file = new File(System.getProperty("user.dir"), stderrFile);
                    }
                    File parent = file.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    errFos = new FileOutputStream(file, stderrAppend);
                    System.setErr(new PrintStream(errFos));
                } catch (IOException e) {
                    System.err.println(baseCmd + ": " + stderrFile + ": No such file or directory");
                    continue;
                }
            }

            try {
                if (baseCmd.equals("exit")) {
                    if (outFos != null)
                        outFos.close();
                    if (errFos != null)
                        errFos.close();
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
                } else if (baseCmd.equals("jobs")) {
                    // Remove jobs already reported as Done from a previous jobs/reap call
                    backgroundJobs.removeIf(j -> j.reported);
                    int size = backgroundJobs.size();
                    for (int ji = 0; ji < size; ji++) {
                        Job job = backgroundJobs.get(ji);
                        String marker;
                        if (ji == size - 1) {
                            marker = "+";
                        } else if (ji == size - 2) {
                            marker = "-";
                        } else {
                            marker = " ";
                        }
                        boolean running = job.isRunning();
                        String status = running ? "Running" : "Done";
                        if (!running) {
                            job.reported = true; // remove on next call
                        }
                        String paddedStatus = String.format("%-24s", status);
                        // Done jobs strip trailing &
                        String cmdDisplay = running ? job.command
                                : job.command.replaceAll("\s*&\s*$", "").trim();
                        System.out.println("[" + job.jobNumber + "]" + marker + " " + paddedStatus + cmdDisplay);
                    }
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
                    if (arg.equals("echo") || arg.equals("exit") || arg.equals("type") || arg.equals("pwd")
                            || arg.equals("cd") || arg.equals("jobs")) {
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
                    File execFile = null;

                    if (baseCmd.startsWith("/") || baseCmd.startsWith("./") || baseCmd.startsWith("../")) {
                        File file = new File(baseCmd);
                        if (!file.isAbsolute()) {
                            file = new File(System.getProperty("user.dir"), baseCmd);
                        }
                        try {
                            File canonicalFile = file.getCanonicalFile();
                            if (canonicalFile.exists() && canonicalFile.canExecute()) {
                                execFile = canonicalFile;
                            }
                        } catch (IOException e) {
                        }
                    } else if (pathEnv != null) {
                        String[] directories = pathEnv.split(File.pathSeparator);
                        for (String dir : directories) {
                            File file = new File(dir, baseCmd);
                            if (file.exists() && file.canExecute()) {
                                execFile = file;
                                break;
                            }
                        }
                    }

                    if (execFile != null) {
                        List<String> fullCommand = new ArrayList<>();
                        fullCommand.add("bash");
                        fullCommand.add("-c");

                        StringBuilder execCmd = new StringBuilder();
                        execCmd.append("exec -a '").append(baseCmd.replace("'", "'\\''")).append("' ");
                        execCmd.append("'").append(execFile.getAbsolutePath().replace("'", "'\\''")).append("'");
                        for (int i = 1; i < cmdTokens.size(); i++) {
                            execCmd.append(" ");
                            execCmd.append("'").append(cmdTokens.get(i).replace("'", "'\\''")).append("'");
                        }

                        fullCommand.add(execCmd.toString());

                        ProcessBuilder pb = new ProcessBuilder(fullCommand);
                        pb.directory(new File(System.getProperty("user.dir")));

                        if (stdoutFile != null) {
                            File outputFile = new File(stdoutFile);
                            if (!outputFile.isAbsolute()) {
                                outputFile = new File(System.getProperty("user.dir"), stdoutFile);
                            }
                            if (stdoutAppend) {
                                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(outputFile));
                            } else {
                                pb.redirectOutput(ProcessBuilder.Redirect.to(outputFile));
                            }
                        } else {
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        }

                        if (stderrFile != null) {
                            File errorFile = new File(stderrFile);
                            if (!errorFile.isAbsolute()) {
                                errorFile = new File(System.getProperty("user.dir"), stderrFile);
                            }
                            if (stderrAppend) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(errorFile));
                            } else {
                                pb.redirectError(ProcessBuilder.Redirect.to(errorFile));
                            }
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }

                        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

                        try {
                            Process process = pb.start();
                            if (backgroundJob) {
                                // Remove already-reported Done jobs before assigning a new number
                                backgroundJobs.removeIf(j -> j.reported);
                                // Recycle: max job number of remaining active jobs +1; or 1 if empty
                                int jobNum = backgroundJobs.stream()
                                        .mapToInt(j -> j.jobNumber).max().orElse(0) + 1;
                                // Build command string (without & suffix, matching original input minus &)
                                String cmdStr = String.join(" ", cmdTokens);
                                backgroundJobs.add(new Job(jobNum, process.pid(), cmdStr, process));
                                System.out.println("[" + jobNum + "] " + process.pid());
                            } else {
                                process.waitFor();
                            }
                        } catch (IOException e) {
                        }
                        executed = true;
                    }

                    if (!executed) {
                        System.out.println(baseCmd + ": command not found");
                    }
                }
            } finally {
                if (outFos != null) {
                    outFos.close();
                }
                if (errFos != null) {
                    errFos.close();
                }
                System.setOut(originalOut);
                System.setErr(originalErr);
            }
        }
    }

    private static final java.util.Set<String> BUILTINS = new java.util.HashSet<>(
            java.util.Arrays.asList("echo", "exit", "pwd", "cd", "type", "jobs"));

    /**
     * Builds a ProcessBuilder for use in a pipeline.
     * Builtins are wrapped in a bash -c script so they can participate in pipes.
     * External commands are resolved via PATH normally.
     */
    private static ProcessBuilder buildProcessForPipeline(List<String> cmdTokens) throws IOException {
        String baseCmd = cmdTokens.get(0);
        if (BUILTINS.contains(baseCmd)) {
            // Wrap builtin in bash so it can be piped
            StringBuilder sb = new StringBuilder();
            for (String t : cmdTokens) {
                sb.append("'").append(t.replace("'", "'\''")).append("' ");
            }
            // Map our builtins: echo, pwd work natively in bash.
            // type needs to know our builtin list.
            if (baseCmd.equals("type")) {
                // Implement type output inline in bash
                StringBuilder typeScript = new StringBuilder();
                for (int i = 1; i < cmdTokens.size(); i++) {
                    String arg = cmdTokens.get(i);
                    if (BUILTINS.contains(arg)) {
                        typeScript.append("echo '").append(arg).append(" is a shell builtin'; ");
                    } else {
                        typeScript.append("p=$(command -v '").append(arg.replace("'", "'\''"))
                                .append("' 2>/dev/null); if [ -n \"$p\" ]; then echo \"")
                                .append(arg).append(" is $p\"; else echo '")
                                .append(arg).append(": not found'; fi; ");
                    }
                }
                ProcessBuilder pb = new ProcessBuilder("bash", "-c", typeScript.toString());
                pb.directory(new File(System.getProperty("user.dir")));
                return pb;
            }
            // echo, pwd and others work fine via bash directly
            ProcessBuilder pb = new ProcessBuilder("bash", "-c", sb.toString().trim());
            pb.directory(new File(System.getProperty("user.dir")));
            return pb;
        }
        return buildExternalProcess(cmdTokens, null, null, false, false);
    }

    private static ProcessBuilder buildExternalProcess(List<String> cmdTokens,
            String stdoutFile, String stderrFile, boolean stdoutAppend, boolean stderrAppend) {
        String baseCmd = cmdTokens.get(0);
        String pathEnv = System.getenv("PATH");
        File execFile = null;

        if (baseCmd.startsWith("/") || baseCmd.startsWith("./") || baseCmd.startsWith("../")) {
            File file = new File(baseCmd);
            if (!file.isAbsolute()) {
                file = new File(System.getProperty("user.dir"), baseCmd);
            }
            try {
                File canonicalFile = file.getCanonicalFile();
                if (canonicalFile.exists() && canonicalFile.canExecute()) {
                    execFile = canonicalFile;
                }
            } catch (IOException e) {
            }
        } else if (pathEnv != null) {
            for (String dir : pathEnv.split(File.pathSeparator)) {
                File file = new File(dir, baseCmd);
                if (file.exists() && file.canExecute()) {
                    execFile = file;
                    break;
                }
            }
        }

        if (execFile == null)
            return null;

        StringBuilder execCmd = new StringBuilder();
        execCmd.append("exec -a '").append(baseCmd.replace("'", "\'\''")).append("' ");
        execCmd.append("'").append(execFile.getAbsolutePath().replace("'", "\'\''")).append("'");
        for (int i = 1; i < cmdTokens.size(); i++) {
            execCmd.append(" '").append(cmdTokens.get(i).replace("'", "\'\''")).append("'");
        }

        ProcessBuilder pb = new ProcessBuilder("bash", "-c", execCmd.toString());
        pb.directory(new File(System.getProperty("user.dir")));
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        return pb;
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
                    char next = command.charAt(i + 1);
                    currentToken.append(next);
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