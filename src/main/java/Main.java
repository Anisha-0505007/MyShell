import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        System.out.print("$ ");

        Scanner scanner = new Scanner(System.in);
        String command = scanner.nextLine();
        // Print the result of the first command
        if (command.equals("exit")) {
            return;
        } else if (command.startsWith("echo ")) {
            System.out.println(command.substring( 5));
        } else {
            System.out.println(command + ": command not found");
        }

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();
            if (input.equals("exit")) {
                break;
            }
            else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            } else {
                System.out.println(input + ": command not found");
            }
            //System.out.println(input+ ": command not found");
        }
    }
}
