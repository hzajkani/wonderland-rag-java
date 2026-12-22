package wonderland.engine;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Component;

/** The conversation in the terminal. */
@Component
public class ChatLoop {

    private final ChatEngine chatEngine;

    public ChatLoop(ChatEngine chatEngine) {
        this.chatEngine = chatEngine;
    }

    public void run() {
        IO.println("--- Chat Started ---");
        IO.println("Type 'exit' or 'quit' to end the conversation.");
        IO.println("--------------------");

        while (true) {
            String message = IO.readln("\nYou: ");

            if (message == null || message.strip().toLowerCase().matches("exit|quit")) {
                IO.println("\nBot: Goodbye!");
                return;
            }
            if (message.isBlank()) {
                continue;
            }
            try {
                IO.println("\nBot: " + chatEngine.chat(message));
            } catch (RuntimeException e) {
                // For example 429, the rate limit: show the reason and keep the conversation alive
                IO.println("\n[" + NestedExceptionUtils.getMostSpecificCause(e).getMessage() + "]");
            }
        }
    }
}
