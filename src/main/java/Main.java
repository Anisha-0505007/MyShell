import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.io.IOException;

public class Main {
    private static boolean rawModeEnabled = false;
    private static final java.util.List<BackgroundJob> jobs = new java.util.ArrayList<>();
    private static final java.util.Map<String, String> shellVariables = new java.util.LinkedHashMap<>();

    private static int getNextJobId() {
        jobs.removeIf(job -> !isJobAlive(job)); // remove finished jobs first
        if (jobs.isEmpty()) {
            return 1;
        }
        int maxId = 0;
        for (BackgroundJob job : jobs) {
            if (job.id > maxId) {
                maxId = job.id;
            }
        }
        return maxId + 1;
    }

    private static class BackgroundJob {
        final int id;
        final Process process;
        final String commandLine;

        BackgroundJob(int id, Process process, String commandLine) {
            this.id = id;
            this.process = process;
            this.commandLine = commandLine;
        }

        String getStatus() {
            return process.isAlive() ? "Running" : "Done";
        }

        String formatLine(boolean isMostRecent) {
            String marker = isMostRecent ? "+" : " ";
            String paddedStatus = String.format("%-24s", getStatus());
            return "[" + id + "]" + marker + "  " + paddedStatus + commandLine + " &";
        }
    }

    public static void main(String[] args) throws Exception {
        boolean isInteractive = System.console() != null;
        rawModeEnabled = false;

        if (isInteractive) {
            rawModeEnabled = setRawMode();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                if (rawModeEnabled) {
                    setCookedMode();
                }
            }));
        }

        File currentDirectory = new File(System.getProperty("user.dir"));
        java.util.Scanner scanner = isInteractive ? null : new java.util.Scanner(System.in);

        while (true) {
            if (isInteractive) {
                reapCompletedJobs(System.out, true);
                clearCurrentLine(System.out);
                System.out.print("$ ");
                System.out.flush();
            }

            String input;
            if (isInteractive && rawModeEnabled) {
                input = readLineRaw(currentDirectory);
            } else if (isInteractive) {
                input = readLineNormal();
            } else {
                if (!scanner.hasNextLine()) {
                    input = null;
                } else {
                    input = scanner.nextLine();
                }
            }

            if (input == null) {
                break;
            }

            if (!isInteractive) {
                reapCompletedJobs(System.out, false);
            }

            input = expandVariables(input);

            // Check for pipe
            List<String> pipeSegments = splitOnPipe(input);
            if (pipeSegments.size() > 1) {
                List<String[]> allArgs = new ArrayList<>();
                boolean anyBuiltin = false;
                for (String segment : pipeSegments) {
                    String[] segArgs = splitArguments(segment.trim());
                    allArgs.add(segArgs);
                    if (segArgs.length > 0 && isBuiltinCommand(segArgs[0])) {
                        anyBuiltin = true;
                    }
                }

                if (!anyBuiltin) {
                    // All external - use startPipeline for parallel streaming
                    List<ProcessBuilder> builders = new ArrayList<>();
                    for (String[] segArgs : allArgs) {
                        if (segArgs.length == 0) continue;
                        List<String> cmdArgs = new ArrayList<>();
                        for (String p : segArgs) cmdArgs.add(p);
                        ProcessBuilder pb = new ProcessBuilder(cmdArgs);
                        pb.directory(currentDirectory);
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        builders.add(pb);
                    }
                    if (!builders.isEmpty()) {
                        builders.get(0).redirectInput(ProcessBuilder.Redirect.INHERIT);
                        builders.get(builders.size() - 1).redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        List<Process> processes = ProcessBuilder.startPipeline(builders);
                        for (Process p : processes) {
                            p.waitFor();
                        }
                    }
                } else {
                    // Mixed pipeline with builtins - sequential byte passing
                    byte[] pipeData = null;
                    for (int idx = 0; idx < allArgs.size(); idx++) {
                        String[] pipeArgs = allArgs.get(idx);
                        if (pipeArgs.length == 0) continue;
                        boolean isLast = (idx == allArgs.size() - 1);
                        boolean isBuiltin = isBuiltinCommand(pipeArgs[0]);

                        if (isBuiltin) {
                            if (isLast) {
                                executeBuiltinPipeline(pipeArgs, currentDirectory, System.out, System.err);
                            } else {
                                pipeData = executeBuiltinCapture(pipeArgs, currentDirectory);
                            }
                        } else {
                            List<String> cmdArgs = new ArrayList<>();
                            for (String p : pipeArgs) cmdArgs.add(p);
                            ProcessBuilder pb = new ProcessBuilder(cmdArgs);
                            pb.directory(currentDirectory);
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                            if (pipeData == null && idx == 0) {
                                pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                            }
                            if (isLast) {
                                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                            }

                            Process process = pb.start();

                            if (pipeData != null) {
                                process.getOutputStream().write(pipeData);
                                process.getOutputStream().close();
                                pipeData = null;
                            }

                            if (isLast) {
                                process.waitFor();
                            } else {
                                pipeData = process.getInputStream().readAllBytes();
                                process.waitFor();
                            }
                        }
                    }
                }
                continue;
            }

            String[] parts = splitArguments(input);
            if (parts.length == 0) {
                continue;
            }

            String outputRedirect = null;
            boolean outputAppend = false;
            String errorRedirect = null;
            boolean errorAppend = false;
            List<String> partsList = new ArrayList<>();
            for (String part : parts) {
                partsList.add(part);
            }
            for (int i = 0; i < partsList.size(); i++) {
                String part = partsList.get(i);
                if ((part.equals(">") || part.equals("1>")) && i + 1 < partsList.size()) {
                    outputRedirect = partsList.get(i + 1);
                    outputAppend = false;
                    partsList.remove(i + 1);
                    partsList.remove(i);
                    i--;
                } else if ((part.equals(">>") || part.equals("1>>")) && i + 1 < partsList.size()) {
                    outputRedirect = partsList.get(i + 1);
                    outputAppend = true;
                    partsList.remove(i + 1);
                    partsList.remove(i);
                    i--;
                } else if ((part.equals("2>>")) && i + 1 < partsList.size()) {
                    errorRedirect = partsList.get(i + 1);
                    errorAppend = true;
                    partsList.remove(i + 1);
                    partsList.remove(i);
                    i--;
                } else if (part.equals("2>") && i + 1 < partsList.size()) {
                    errorRedirect = partsList.get(i + 1);
                    errorAppend = false;
                    partsList.remove(i + 1);
                    partsList.remove(i);
                    i--;
                }
            }

            boolean background = false;
            if (!partsList.isEmpty() && "&".equals(partsList.get(partsList.size() - 1))) {
                background = true;
                partsList.remove(partsList.size() - 1);
            }

            parts = partsList.toArray(new String[0]);
            if (parts.length == 0) {
                continue;
            }

            String command = parts[0];
            if (command.equals("exit")) {
                break;
            }

            PrintStream outputStream = System.out;
            PrintStream errorStream = System.err;
            File redirectFile = null;
            File errorRedirectFile = null;
            boolean ownsOutputStream = false;
            boolean ownsErrorStream = false;
            if (outputRedirect != null) {
                redirectFile = outputRedirect.startsWith("/") ? new File(outputRedirect) : new File(currentDirectory, outputRedirect);
                outputStream = new PrintStream(new FileOutputStream(redirectFile, outputAppend));
                ownsOutputStream = true;
            }
            if (errorRedirect != null) {
                errorRedirectFile = errorRedirect.startsWith("/") ? new File(errorRedirect) : new File(currentDirectory, errorRedirect);
                errorStream = new PrintStream(new FileOutputStream(errorRedirectFile, errorAppend));
                ownsErrorStream = true;
            }

            try {
                if (command.equals("echo")) {
                    StringBuilder output = new StringBuilder();
                    for (int i = 1; i < parts.length; i++) {
                        if (i > 1) {
                            output.append(' ');
                        }
                        output.append(parts[i]);
                    }
                    rawPrintln(outputStream, output.toString());
                } else if (command.equals("pwd")) {
                    rawPrintln(outputStream, currentDirectory.getAbsolutePath());
                } else if (command.equals("cd")) {
                    if (parts.length < 2) {
                        continue;
                    }
                    String target = parts[1];
                    if (target.equals("~")) {
                        String home = System.getenv("HOME");
                        File targetDir = home == null ? null : new File(home);
                        if (targetDir != null && targetDir.exists() && targetDir.isDirectory()) {
                            currentDirectory = targetDir.getCanonicalFile();
                        } else {
                            errorStream.println("cd: ~: No such file or directory");
                        }
                    } else {
                        File targetDir = target.startsWith("/") ? new File(target) : new File(currentDirectory, target);
                        if (targetDir.exists() && targetDir.isDirectory()) {
                            currentDirectory = targetDir.getCanonicalFile();
                        } else {
                            errorStream.println("cd: " + target + ": No such file or directory");
                        }
                    }
                } else if (command.equals("complete") && parts.length > 2 && parts[1].equals("-p")) {
                    rawPrintln(outputStream, "complete: " + parts[2] + ": no completion specification");
                } else if (command.equals("jobs")) {
                    printJobs(outputStream, isInteractive);
                } else if (command.equals("declare") && parts.length > 2 && parts[1].equals("-p")) {
                    String varName = parts[2];
                    if (shellVariables.containsKey(varName)) {
                        rawPrintln(outputStream, "declare -- " + varName + "=\"" + shellVariables.get(varName) + "\"");
                    } else {
                        rawPrintln(errorStream, "declare: " + varName + ": not found");
                    }
                } else if (command.equals("declare") && parts.length > 1) {
                    String arg = parts[1];
                    int eq = arg.indexOf('=');
                    if (eq != -1) {
                        String varName = arg.substring(0, eq);
                        String varValue = arg.substring(eq + 1);
                        if (isValidIdentifier(varName)) {
                            shellVariables.put(varName, varValue);
                        } else {
                            rawPrintln(errorStream, "declare: `" + arg + "': not a valid identifier");
                        }
                    }
                } else if (command.equals("type") && parts.length > 1 && (parts[1].equals("exit") || parts[1].equals("echo") || parts[1].equals("pwd") || parts[1].equals("cd") || parts[1].equals("type") || parts[1].equals("complete") || parts[1].equals("jobs") || parts[1].equals("declare"))) {
                    rawPrintln(outputStream, parts[1] + " is a shell builtin");
                } else if (command.equals("type") && parts.length > 1) {
                    String cmd = parts[1];
                    File executable = findExecutable(cmd);
                    if (executable != null) {
                        rawPrintln(outputStream, cmd + " is " + executable.getPath());
                    } else {
                        rawPrintln(errorStream, cmd + ": not found");
                    }
                } else {
                    File executable = findExecutable(parts[0]);
                    if (executable != null) {
                        List<String> commandArgs = new ArrayList<>();
                        for (String part : parts) {
                            commandArgs.add(part);
                        }
                        ProcessBuilder builder = new ProcessBuilder(commandArgs);
                        builder.directory(currentDirectory);
                        if (redirectFile != null) {
                            if (outputAppend) {
                                builder.redirectOutput(ProcessBuilder.Redirect.appendTo(redirectFile));
                            } else {
                                builder.redirectOutput(redirectFile);
                            }
                        } else {
                            builder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        }
                        if (errorRedirectFile != null) {
                            if (errorAppend) {
                                builder.redirectError(ProcessBuilder.Redirect.appendTo(errorRedirectFile));
                            } else {
                                builder.redirectError(errorRedirectFile);
                            }
                        } else {
                            builder.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }
                        Process process = builder.start();
                        if (background) {
                            jobs.removeIf(job -> !isJobAlive(job));
                            int jobId = getNextJobId();
                            jobs.add(new BackgroundJob(
                                jobId,
                                process,
                                String.join(" ", parts)
                            ));
                            if (isInteractive) {
                                clearCurrentLine(outputStream);
                            }
                            rawPrintln(outputStream,
                                "[" + jobId + "] " + process.pid());
                        } else {
                            process.waitFor();
                        }
                    } else {
                        if (errorRedirect != null) {
                            rawPrintln(errorStream, input + ": command not found");
                        } else {
                            rawPrintln(outputStream, input + ": command not found");
                        }
                    }
                }
            } finally {
                if (ownsOutputStream) {
                    outputStream.close();
                }
                if (ownsErrorStream) {
                    errorStream.close();
                }
            }
    }
    }

    private static File findExecutable(String cmd) {
        String path = System.getenv("PATH");
        if (path == null) {
            return null;
        }

        for (String dir : path.split(File.pathSeparator, -1)) {
            File file = dir.isEmpty() ? new File(cmd) : new File(dir, cmd);
            if (isExecutable(file)) {
                return file;
            }
        }
        return null;
    }

    private static void handleCommandCompletion(
            StringBuilder buffer,
            File currentDirectory) {
        String fullInput = buffer.toString();
        String prefix = getFilenameCompletionPrefix(fullInput);

        java.util.Set<String> candidates = new java.util.TreeSet<>();
        String[] builtins = {"exit", "echo", "pwd", "cd", "type", "complete", "jobs", "declare"};
        for (String builtin : builtins) {
            if (builtin.startsWith(prefix)) {
                candidates.add(builtin);
            }
        }

        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator, -1)) {
                File directory = dir.isEmpty() ? currentDirectory : new File(dir);
                File[] files = directory.listFiles();
                if (files == null) {
                    continue;
                }
                for (File file : files) {
                    String name = file.getName();
                    if (name.startsWith(prefix) && isExecutable(file)) {
                        candidates.add(name);
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            beep();
            return;
        }

        String replacement;
        if (candidates.size() == 1) {
            replacement = candidates.iterator().next();
        } else {
            replacement = getLongestCommonPrefix(candidates);
        }

        if (replacement.length() > prefix.length()) {
            int start = fullInput.length() - prefix.length();
            buffer.replace(start, buffer.length(), replacement);
            if (candidates.size() == 1 && !replacement.endsWith("/")) {
                buffer.append(' ');
            }
            String updated = buffer.toString();
            String delta = updated.substring(fullInput.length());
            System.out.print(delta);
            System.out.flush();
            lastTabPrefix = "";
            lastTabTime = 0;
            return;
        }

        long now = System.currentTimeMillis();
        if (!prefix.equals(lastTabPrefix) || now - lastTabTime > 1000) {
            beep();
            lastTabPrefix = prefix;
            lastTabTime = now;
            return;
        }

        System.out.println();
        boolean first = true;
        for (String candidate : candidates) {
            if (!first) {
                System.out.print("  ");
            }
            System.out.print(candidate);
            first = false;
        }
        System.out.println();
        System.out.print("$ ");
        System.out.print(buffer.toString());
        System.out.flush();
        lastTabPrefix = "";
        lastTabTime = 0;
    }

    private static boolean isExecutable(File file) {
        if (file == null || !file.exists() || !file.isFile()) {
            return false;
        }
        if (file.canExecute()) {
            return true;
        }
        if (File.separatorChar == '\\') {
            String name = file.getName().toLowerCase();
            return name.endsWith(".exe") || name.endsWith(".bat") || name.endsWith(".cmd") || name.endsWith(".com");
        }
        return false;
    }

    private static boolean setRawMode() {
        rawModeEnabled = false;
        try {
            String[] cmd = {"/bin/sh", "-c", "stty raw -echo opost onlcr </dev/tty"};
            Process p = Runtime.getRuntime().exec(cmd);
            if (p.waitFor() == 0) {
                rawModeEnabled = true;
            }
        } catch (Exception e) {
            // Ignore
        }
        return rawModeEnabled;
    }

    private static void setCookedMode() {
        try {
            String[] cmd = {"/bin/sh", "-c", "stty sane </dev/tty"};
            Process p = Runtime.getRuntime().exec(cmd);
            p.waitFor();
        } catch (Exception e) {
            // Ignore
        }
    }

    private static String readLineNormal() {
        java.util.Scanner scanner = new java.util.Scanner(System.in);
        if (!scanner.hasNextLine()) {
            return null;
        }
        return scanner.nextLine();
    }

    private static String readLineRaw(File currentDirectory) {
        StringBuilder line = new StringBuilder();
        try {
            while (true) {
                int value = System.in.read();
                if (value == -1) {
                    return null;
                }
                char ch = (char) value;
                if (ch == '\r' || ch == '\n') {
                    System.out.println();
                    return line.toString();
                }
                if (ch == '\t') {
                    if (line.indexOf(" ") == -1) {
                        handleCommandCompletion(line, currentDirectory);
                    } else {
                        handleTabCompletion(line, currentDirectory);
                    }
                    continue;
                }
                if (ch == 4) { // Ctrl-D
                    return null;
                }
                if (ch == 3) { // Ctrl-C
                    System.out.println();
                    return "";
                }
                if (ch == 127 || ch == 8) {
                    if (line.length() > 0) {
                        line.setLength(line.length() - 1);
                        System.out.print("\b \b");
                        System.out.flush();
                    }
                    continue;
                }
                if (Character.isISOControl(ch)) {
                    continue;
                }
                line.append(ch);
                System.out.print(ch);
                System.out.flush();
            }
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private static long lastTabTime = 0;
    private static String lastTabPrefix = "";

    private static void handleTabCompletion(
            StringBuilder buffer,
            File currentDirectory) {
        String fullInput = buffer.toString();
        String prefix =
                getFilenameCompletionPrefix(fullInput);
        java.util.Set<String> matches =
                getFilenameMatches(
                        currentDirectory,
                        prefix);
        if (matches.isEmpty()) {
            beep();
            return;
        }
        String replacement;
        if (matches.size() == 1) {
            replacement = matches.iterator().next();
        } else {
            replacement =
                    getLongestCommonPrefix(matches);
        }
        // COMPLETE IMMEDIATELY IF POSSIBLE
        if (replacement.length() > prefix.length()) {
            int start =
                    fullInput.length()
                    - prefix.length();
            buffer.replace(
                    start,
                    buffer.length(),
                    replacement);
            if (matches.size() == 1
                    && !replacement.endsWith("/")) {
                buffer.append(' ');
            }
            // PRINT ONLY THE NEW PART
            String updated =
                    buffer.toString();
            String delta =
                    updated.substring(
                            fullInput.length());
            System.out.print(delta);
            System.out.flush();
            lastTabPrefix = "";
            lastTabTime = 0;
            return;
        }
        long now =
                System.currentTimeMillis();
        // FIRST TAB → BELL
        if (!prefix.equals(lastTabPrefix)
                || now - lastTabTime > 1000) {
            beep();
            lastTabPrefix = prefix;
            lastTabTime = now;
            return;
        }
        // SECOND TAB → OPTIONS
        System.out.println();
        boolean first = true;
        for (String match : matches) {
            if (!first) {
                System.out.print("  ");
            }
            System.out.print(match);
            first = false;
        }
        System.out.println();
        System.out.print("$ ");
        System.out.print(buffer);
        System.out.flush();
        lastTabPrefix = "";
        lastTabTime = 0;
    }

    private static void resetTabCompletion() {
        lastTabPrefix = "";
        lastTabTime = 0;
    }

    private static void clearCurrentLine(PrintStream out) {
        out.print("\r\033[2K");
        out.flush();
    }

    /** Prints a line using \r\n when in raw mode so the cursor resets to column 0. */
    private static void rawPrintln(PrintStream out, String text) {
        out.print(text);
        out.print("\r\n");
        out.flush();
    }

    private static void beep() {
        System.out.print("\007");
        System.out.flush();
    }

    private static String getLongestCommonPrefix(java.util.Collection<String> strs) {
        if (strs == null || strs.isEmpty()) {
            return "";
        }
        String prefix = strs.iterator().next();
        for (String s : strs) {
            while (!s.startsWith(prefix)) {
                prefix = prefix.substring(0, prefix.length() - 1);
                if (prefix.isEmpty()) {
                    return "";
                }
            }
        }
        return prefix;
    }

    static String formatJobLine(int id, String status, String commandLine, String marker) {
        String paddedStatus = String.format("%-24s", status);
        String suffix = "Running".equals(status) ? " &" : "";
        return String.format("[%d]%s  %s %s%s", id, marker, paddedStatus, commandLine, suffix);
    }

    private static boolean isJobAlive(BackgroundJob job) {
        try {
            job.process.exitValue();
            return false;
        } catch (IllegalThreadStateException e) {
            return true;
        }
    }

    private static void reapCompletedJobs(PrintStream out, boolean isInteractive) {
        try { Thread.sleep(20); } catch (InterruptedException e) {}
        java.util.List<BackgroundJob> currentJobs = new java.util.ArrayList<>(jobs);
        currentJobs.sort((a, b) -> Integer.compare(a.id, b.id));
        boolean printedAny = false;
        for (int index = 0; index < currentJobs.size(); index++) {
            BackgroundJob job = currentJobs.get(index);
            if (!isJobAlive(job)) {
                if (!printedAny && isInteractive) {
                    clearCurrentLine(out);
                    printedAny = true;
                }
                String marker;
                if (index == currentJobs.size() - 1) {
                    marker = "+";
                } else if (index == currentJobs.size() - 2) {
                    marker = "-";
                } else {
                    marker = " ";
                }
                rawPrintln(out, formatJobLine(job.id, "Done", job.commandLine, marker));
            }
        }
        jobs.removeIf(job -> !isJobAlive(job));
    }

    private static void printJobs(PrintStream out, boolean isInteractive) {
        try { Thread.sleep(20); } catch (InterruptedException e) {}
        java.util.List<BackgroundJob> currentJobs = new java.util.ArrayList<>(jobs);
        currentJobs.sort((a, b) -> Integer.compare(a.id, b.id));
        if (isInteractive) {
            clearCurrentLine(out);
        }
        for (int index = 0; index < currentJobs.size(); index++) {
            BackgroundJob job = currentJobs.get(index);
            String status = isJobAlive(job) ? "Running" : "Done";
            String marker;
            if (index == currentJobs.size() - 1) {
                marker = "+";
            } else if (index == currentJobs.size() - 2) {
                marker = "-";
            } else {
                marker = " ";
            }
            rawPrintln(out, formatJobLine(job.id, status, job.commandLine, marker));
        }
        jobs.removeIf(job -> !isJobAlive(job));
    }

    static String getFilenameCompletionPrefix(String input) {
        int lastSpace = input.lastIndexOf(' ');
        if (lastSpace == -1) {
            return input;
        }
        return input.substring(lastSpace + 1);
    }

    static java.util.Set<String> getFilenameMatches(File currentDirectory, String prefix) {
        java.util.Set<String> matches = new java.util.TreeSet<>();
        File searchDirectory = currentDirectory;
        String pathPrefix = prefix;
        String directoryPath = "";
        int lastSlash = prefix.lastIndexOf('/');
        if (lastSlash != -1) {
            directoryPath = prefix.substring(0, lastSlash + 1);
            pathPrefix = prefix.substring(lastSlash + 1);
            File dirFile = directoryPath.startsWith("/")
                    ? new File(directoryPath)
                    : new File(currentDirectory, directoryPath);
            if (dirFile.exists() && dirFile.isDirectory()) {
                searchDirectory = dirFile;
            } else {
                return matches;
            }
        }
        File[] files = searchDirectory.listFiles();
        if (files == null) {
            return matches;
        }
        for (File file : files) {
            String name = file.getName();
            if (name.startsWith(pathPrefix)) {
                if (file.isDirectory()) {
                    matches.add(directoryPath + name + "/");
                } else {
                    matches.add(directoryPath + name);
                }
            }
        }
        return matches;
    }

    private static boolean isValidIdentifier(String name) {
        if (name == null || name.isEmpty()) return false;
        char first = name.charAt(0);
        if (!Character.isLetter(first) && first != '_') return false;
        for (int i = 1; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (!Character.isLetterOrDigit(ch) && ch != '_') return false;
        }
        return true;
    }

    private static String expandVariables(String input) {
        StringBuilder result = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (ch == '\\' && !inSingleQuote) {
                result.append(ch);
                if (i + 1 < input.length()) {
                    result.append(input.charAt(i + 1));
                    i++;
                }
            } else if (ch == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                result.append(ch);
            } else if (ch == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                result.append(ch);
            } else if (ch == '$' && !inSingleQuote) {
                if (i + 1 < input.length() && input.charAt(i + 1) == '{') {
                    // ${VAR} form
                    int closeBrace = input.indexOf('}', i + 2);
                    if (closeBrace != -1) {
                        String varName = input.substring(i + 2, closeBrace);
                        String value = shellVariables.getOrDefault(varName, "");
                        result.append(value);
                        i = closeBrace;
                    } else {
                        result.append(ch);
                    }
                } else {
                    // $VAR form
                    int start = i + 1;
                    int end = start;
                    while (end < input.length()) {
                        char c = input.charAt(end);
                        if (Character.isLetterOrDigit(c) || c == '_') {
                            end++;
                        } else {
                            break;
                        }
                    }
                    if (end > start) {
                        String varName = input.substring(start, end);
                        String value = shellVariables.getOrDefault(varName, "");
                        result.append(value);
                        i = end - 1;
                    } else {
                        result.append(ch);
                    }
                }
            } else {
                result.append(ch);
            }
        }
        return result.toString();
    }

    private static boolean isBuiltinCommand(String cmd) {
        return cmd.equals("exit") || cmd.equals("echo") || cmd.equals("pwd") ||
               cmd.equals("cd") || cmd.equals("type") || cmd.equals("complete") ||
               cmd.equals("jobs") || cmd.equals("declare");
    }

    private static byte[] executeBuiltinCapture(String[] parts, File currentDirectory) {
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        String command = parts[0];
        try {
            if (command.equals("echo")) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < parts.length; i++) {
                    if (i > 1) sb.append(' ');
                    sb.append(parts[i]);
                }
                baos.write((sb.toString() + "\n").getBytes());
            } else if (command.equals("pwd")) {
                baos.write((currentDirectory.getAbsolutePath() + "\n").getBytes());
            } else if (command.equals("type") && parts.length > 1) {
                String cmd = parts[1];
                if (isBuiltinCommand(cmd)) {
                    baos.write((cmd + " is a shell builtin\n").getBytes());
                } else {
                    File executable = findExecutable(cmd);
                    if (executable != null) {
                        baos.write((cmd + " is " + executable.getPath() + "\n").getBytes());
                    }
                }
            }
        } catch (IOException e) {
            // ignore
        }
        return baos.toByteArray();
    }

    private static void executeBuiltinPipeline(String[] parts, File currentDirectory, PrintStream out, PrintStream err) {
        String command = parts[0];
        if (command.equals("echo")) {
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < parts.length; i++) {
                if (i > 1) sb.append(' ');
                sb.append(parts[i]);
            }
            rawPrintln(out, sb.toString());
        } else if (command.equals("pwd")) {
            rawPrintln(out, currentDirectory.getAbsolutePath());
        } else if (command.equals("type") && parts.length > 1) {
            String cmd = parts[1];
            if (isBuiltinCommand(cmd)) {
                rawPrintln(out, cmd + " is a shell builtin");
            } else {
                File executable = findExecutable(cmd);
                if (executable != null) {
                    rawPrintln(out, cmd + " is " + executable.getPath());
                } else {
                    rawPrintln(err, cmd + ": not found");
                }
            }
        }
    }

    private static List<String> splitOnPipe(String input) {
        List<String> segments = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (ch == '\\' && !inSingleQuote) {
                current.append(ch);
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
            } else if (ch == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                current.append(ch);
            } else if (ch == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                current.append(ch);
            } else if (ch == '|' && !inSingleQuote && !inDoubleQuote) {
                segments.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        segments.add(current.toString().trim());
        return segments;
    }

    private static String[] splitArguments(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean sawQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (ch == '\\') {
                if (!inSingleQuote && !inDoubleQuote) {
                    if (i + 1 < input.length()) {
                        current.append(input.charAt(i + 1));
                        i++;
                    } else {
                        current.append('\\');
                    }
                } else if (inDoubleQuote) {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);
                        if (next == '"' || next == '\\') {
                            current.append(next);
                            i++;
                        } else {
                            current.append('\\');
                            current.append(next);
                            i++;
                        }
                    } else {
                        current.append('\\');
                    }
                } else {
                    current.append(ch);
                }
            } else if (ch == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                sawQuotes = true;
            } else if (ch == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                sawQuotes = true;
            } else if (Character.isWhitespace(ch) && !inSingleQuote && !inDoubleQuote) {
                if (current.length() > 0 || sawQuotes) {
                    args.add(current.toString());
                    current.setLength(0);
                    sawQuotes = false;
                }
            } else {
                current.append(ch);
            }
        }
        if (current.length() > 0 || sawQuotes) {
            args.add(current.toString());
        }
        return args.toArray(new String[0]);
    }
}
