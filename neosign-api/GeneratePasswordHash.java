import java.io.Console;
import java.util.Arrays;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

public class GeneratePasswordHash {

    public static void main(String[] args) {

        Console console = System.console();

        if (console == null) {
            throw new IllegalStateException(
                "Run from a terminal"
            );
        }

        char[] password = console.readPassword(
            "Enter temporary test password: "
        );

        if (password == null || password.length == 0) {
            throw new IllegalArgumentException(
                "Password cannot be empty"
            );
        }

        try {
            BCryptPasswordEncoder encoder =
                new BCryptPasswordEncoder(12);

            System.out.println(
                encoder.encode(new String(password))
            );

        } finally {
            Arrays.fill(password, '\0');
        }
    }
}