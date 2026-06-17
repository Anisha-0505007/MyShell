import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        Scanner scanner = new Scanner(System.in);
        File currentDirectory = new File(System.getProperty("user.dir"));

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();
            String[] parts = splitArguments(input);
            if (parts.length == 0) {
                continue;
            }

            String outputRedirect = null;
            List<String> partsList = new ArrayList<>();
            for (String part : parts) {
                partsList.add(part);
            }
            for (int i = 0; i < partsList.size(); i++) {
                String part = partsList.get(i);
                if ((part.equals(">") || part.equals("1>")) && i + 1 < partsList.size()) {
                    outputRedirect = partsList.get(i + 1);
                    partsList.remove(i + 1);
                    partsList.remove(i);
                    break;
                }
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
            File redirectFile = null;
            boolean ownsOutputStream = false;
            if (outputRedirect != null) {
                redirectFile = outputRedirect.startsWith("/") ? new File(outputRedirect) : new File(currentDirectory, outputRedirect);
                outputStream = new PrintStream(new FileOutputStream(redirectFile));
                ownsOutputStream = true;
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
                        System.out.println("cd: ~: No such file or directory");
                    }
                } else {
                    File targetDir = target.startsWith("/") ? new File(target) : new File(currentDirectory, target);
                    if (targetDir.exists() && targetDir.isDirectory()) {
                        currentDirectory = targetDir.getCanonicalFile();
                    } else {
                        System.out.println("cd: " + target + ": No such file or directory");
                    }
                }
            }
            else if (command.equals("type") && parts.length > 1 && (parts[1].equals("exit") || parts[1].equals("echo") || parts[1].equals("pwd") || parts[1].equals("cd") || parts[1].equals("type"))) {
                outputStream.println(parts[1] + " is a shell builtin");
            } else if (command.equals("type") && parts.length > 1) {
                String cmd = parts[1];
                File executable = findExecutable(cmd);
                if (executable != null) {
                    outputStream.println(cmd + " is " + executable.getPath());
                } else {
                    outputStream.println(cmd + ": not found");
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
                    if (outputRedirect != null) {
                        builder.redirectOutput(redirectFile);
                        builder.redirectError(ProcessBuilder.Redirect.INHERIT);
                    } else {
                        builder.inheritIO();
                    }
                    Process process = builder.start();
                    process.waitFor();
                } else {
                    System.out.println(input + ": command not found");
                }
            }
        } finally {
            if (ownsOutputStream) {
                outputStream.close();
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
            if (file.exists() && file.isFile() && file.canExecute()) {
                return file;
            }
        }
        return null;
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
