package wonderland;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class WonderlandApplication {

    public static void main(String[] args) {
        System.exit(SpringApplication.exit(SpringApplication.run(WonderlandApplication.class, args)));
    }

    @Bean
    ApplicationRunner askOneQuestion(ChatClient.Builder chatClientBuilder) {
        return arguments -> {
            String answer = chatClientBuilder.build()
                    .prompt("Explain in two sentences what a Large Language Model is.")
                    .call()
                    .content();
            IO.println(answer);
        };
    }
}
