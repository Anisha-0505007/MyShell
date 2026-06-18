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
            String tabCompletion = completeBuiltinCommand(input);
            if (tabCompletion != null) {
                System.out.println(tabCompletion);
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
                } else if (command.equals("type") && parts.length > 1 && (parts[1].equals("exit") || parts[1].equals("echo") || parts[1].equals("pwd") || parts[1].equals("cd") || parts[1].equals("type"))) {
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
                        process.waitFor();
                    } else {
                        errorStream.println(input + ": command not found");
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
            if (file.exists() && file.isFile() && file.canExecute()) {
                return file;
            }
        }
        return null;
    }

    private static String completeBuiltinCommand(String input) {
        int tabIndex = input.indexOf('\t');
        if (tabIndex < 0) {
            return null;
        }

        int tokenStart = tabIndex;
        while (tokenStart > 0 && !Character.isWhitespace(input.charAt(tokenStart - 1))) {
            tokenStart--;
        }

        String partial = input.substring(tokenStart, tabIndex);
        String completion = completeBuiltin(partial);
        if (completion == null) {
            return null;
        }

        return input.substring(0, tokenStart) + completion + " " + input.substring(tabIndex + 1);
    }

    private static String completeBuiltin(String partial) {
        String[] builtins = {"echo", "exit"};
        String match = null;
        for (String builtin : builtins) {
            if (builtin.startsWith(partial)) {
                if (match != null) {
                    return null;
                }
                match = builtin;
            }
        }
        return match;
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
