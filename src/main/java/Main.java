import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.io.IOException;

public class Main {
    private static int consecutiveTabs = 0;
    private static String lastTabPrefix = "";
    private static boolean rawModeEnabled = false;
    private static final java.util.List<BackgroundJob> jobs = new java.util.ArrayList<>();

    private static int getNextJobId() {
        java.util.Set<Integer> usedIds = new java.util.TreeSet<>();
        for (BackgroundJob job : jobs) {
            usedIds.add(job.id);
        }
        int nextId = 1;
        for (int used : usedIds) {
            if (used == nextId) {
                nextId++;
            } else if (used > nextId) {
                break;
            }
        }
        return nextId;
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

        if (isInteractive) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                setCookedMode();
            }));
        }

        File currentDirectory = new File(System.getProperty("user.dir"));
        java.util.Scanner scanner = isInteractive ? null : new java.util.Scanner(System.in);

        while (true) {
            if (isInteractive) {
                reapCompletedJobs(System.out);
                System.out.print("$ ");
                System.out.flush();
            }

            String input;
            if (isInteractive) {
                setRawMode();
                input = readLineRaw(currentDirectory);
                setCookedMode();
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
                    outputStream.println(output.toString());
                } else if (command.equals("pwd")) {
                    outputStream.println(currentDirectory.getAbsolutePath());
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
                    outputStream.println("complete: " + parts[2] + ": no completion specification");
                } else if (command.equals("jobs")) {
                    printJobs(outputStream);
                } else if (command.equals("type") && parts.length > 1 && (parts[1].equals("exit") || parts[1].equals("echo") || parts[1].equals("pwd") || parts[1].equals("cd") || parts[1].equals("type") || parts[1].equals("complete") || parts[1].equals("jobs"))) {
                    outputStream.println(parts[1] + " is a shell builtin");
                } else if (command.equals("type") && parts.length > 1) {
                    String cmd = parts[1];
                    File executable = findExecutable(cmd);
                    if (executable != null) {
                        outputStream.println(cmd + " is " + executable.getPath());
                    } else {
                        errorStream.println(cmd + ": not found");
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
                            int jobId = getNextJobId();
                            jobs.add(new BackgroundJob(jobId, process, String.join(" ", parts)));
                            outputStream.println("[" + jobId + "] " + process.pid());
                        } else {
                            process.waitFor();
                        }
                    } else {
                        if (errorRedirect != null) {
                            errorStream.println(input + ": command not found");
                        } else {
                            outputStream.println(input + ": command not found");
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

    private static void setRawMode() {
        rawModeEnabled = false;
        try {
            String[] cmd = {"/bin/sh", "-c", "stty raw -echo </dev/tty"};
            Process p = Runtime.getRuntime().exec(cmd);
            if (p.waitFor() == 0) {
                rawModeEnabled = true;
            }
        } catch (Exception e) {
            // Ignore
        }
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

    private static String readLineRaw(File currentDirectory) throws Exception {
        StringBuilder sb = new StringBuilder();
        while (true) {
            int c = System.in.read();
            if (c != 9) {
                consecutiveTabs = 0;
                lastTabPrefix = "";
            }
            if (c == -1) {
                if (sb.length() == 0) {
                    return null;
                }
                break;
            }
            if (c == 4) { // Ctrl+D
                if (sb.length() == 0) {
                    return null;
                }
                continue;
            }
            if (c == 3) { // Ctrl+C
                System.out.print("^C\r\n");
                System.out.flush();
                return "";
            }
            if (c == 13 || c == 10) { // Enter key
                System.out.print("\r\n");
                System.out.flush();
                break;
            }
            if (c == 127 || c == 8) { // Backspace or Delete
                if (sb.length() > 0) {
                    sb.deleteCharAt(sb.length() - 1);
                    System.out.print("\b \b");
                    System.out.flush();
                }
                continue;
            }
            if (c == 9) { // Tab key
                String current = sb.toString();
                if (current.isEmpty()) {
                    System.out.print("\u0007");
                    System.out.flush();
                    continue;
                }

                int tokenStart = Math.max(current.lastIndexOf(' ') + 1, 0);
                String prefix = current.substring(tokenStart);
                java.util.Set<String> matches = new java.util.TreeSet<>();
                if (tokenStart == 0) {
                    String[] builtins = {"echo", "exit", "pwd", "cd", "type", "complete", "jobs"};
                    for (String b : builtins) {
                        if (b.startsWith(prefix)) {
                            matches.add(b);
                        }
                    }
                    String pathEnv = System.getenv("PATH");
                    if (pathEnv != null) {
                        for (String dir : pathEnv.split(File.pathSeparator, -1)) {
                            File folder = dir.isEmpty() ? currentDirectory : new File(dir);
                            try {
                                if (folder.exists() && folder.isDirectory()) {
                                    File[] files = folder.listFiles();
                                    if (files != null) {
                                        for (File f : files) {
                                            try {
                                                if (isExecutable(f)) {
                                                    String name = f.getName();
                                                    if (name.startsWith(prefix)) {
                                                        matches.add(name);
                                                    }
                                                }
                                            } catch (Exception e) {
                                                // Ignore individual file errors
                                            }
                                        }
                                    }
                                }
                            } catch (Exception e) {
                                // Ignore directory access errors
                            }
                        }
                    }
                }

                matches.addAll(getFilenameMatches(currentDirectory, prefix));

                if (!matches.isEmpty()) {
                    if (matches.size() == 1) {
                        String match = matches.iterator().next();
                        boolean isDirectory = match.endsWith("/");
                        String replacement = match + (isDirectory ? "" : " ");
                        sb.delete(tokenStart, sb.length());
                        sb.append(replacement);
                        String oldLine = "$ " + current;
                        String newLine = "$ " + sb.toString();
                        System.out.print("\r" + newLine);
                        if (oldLine.length() > newLine.length()) {
                            System.out.print(" ".repeat(oldLine.length() - newLine.length()));
                            System.out.print("\r" + newLine);
                        }
                        System.out.flush();
                        consecutiveTabs = 0;
                        lastTabPrefix = "";
                    } else {
                        String lcp = getLongestCommonPrefix(matches);
                        if (lcp.length() > prefix.length()) {
                            sb.replace(tokenStart, sb.length(), lcp);
                            System.out.print(lcp.substring(prefix.length()));
                            System.out.flush();
                            consecutiveTabs = 0;
                            lastTabPrefix = "";
                        } else {
                            if (prefix.equals(lastTabPrefix)) {
                                consecutiveTabs++;
                            } else {
                                consecutiveTabs = 1;
                                lastTabPrefix = prefix;
                            }
                            if (consecutiveTabs == 1) {
                                System.out.print("\u0007");
                                System.out.flush();
                            } else if (consecutiveTabs >= 2) {
                                System.out.print("\r\n" + String.join("  ", matches) + "\r\n$ " + current);
                                System.out.flush();
                                consecutiveTabs = 0;
                            }
                        }
                    }
                } else {
                    System.out.print("\u0007");
                    System.out.flush();
                }
                continue;
            }
            if (c == 27) { // Escape code
                if (System.in.available() > 0) {
                    int next1 = System.in.read();
                    if (next1 == '[') {
                        if (System.in.available() > 0) {
                            int next2 = System.in.read();
                        }
                    }
                }
                continue;
            }
            if (c >= 32 && c <= 126) {
                char ch = (char) c;
                sb.append(ch);
                if (rawModeEnabled) {
                    System.out.print(ch);
                    System.out.flush();
                }
            }
        }
        return sb.toString();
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

    private static void reapCompletedJobs(PrintStream out) {
        java.util.List<BackgroundJob> currentJobs = new java.util.ArrayList<>(jobs);
        currentJobs.sort((a, b) -> Integer.compare(a.id, b.id));
        for (int index = 0; index < currentJobs.size(); index++) {
            BackgroundJob job = currentJobs.get(index);
            if (!isJobAlive(job)) {
                String marker;
                if (index == currentJobs.size() - 1) {
                    marker = "+";
                } else if (index == currentJobs.size() - 2) {
                    marker = "-";
                } else {
                    marker = " ";
                }
                out.println(formatJobLine(job.id, "Done", job.commandLine, marker));
            }
        }
        jobs.removeIf(job -> !isJobAlive(job));
    }

    private static void printJobs(PrintStream out) {
        java.util.List<BackgroundJob> currentJobs = new java.util.ArrayList<>(jobs);
        currentJobs.sort((a, b) -> Integer.compare(a.id, b.id));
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
            out.println(formatJobLine(job.id, status, job.commandLine, marker));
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

    private static String[] splitArguments(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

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
            } else if (ch == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
            } else if (Character.isWhitespace(ch) && !inSingleQuote && !inDoubleQuote) {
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
        return args.toArray(new String[0]);
    }
}
