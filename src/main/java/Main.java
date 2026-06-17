import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        System.out.print("$ ");

        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();
            if (input.equals("exit")) {
                break;
            }

            if (input.equals("echo")) {
                System.out.println("");
            } else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            } else if (input.equals("type exit") || input.equals("type echo") || input.equals("type type")) {
                System.out.println(input.substring(5) + " is a shell builtin");
            } else if (input.startsWith("type ")) {
                System.out.println(input.substring(5) + ": not found");
            } else {
                System.out.println(input + ": command not found");
            }
        }
    }
}
