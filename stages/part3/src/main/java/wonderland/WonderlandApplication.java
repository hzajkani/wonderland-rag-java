package wonderland;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

import wonderland.engine.ChatLoop;

@SpringBootApplication
@ConfigurationPropertiesScan
public class WonderlandApplication {

    public static void main(String[] args) {
        System.exit(SpringApplication.exit(SpringApplication.run(WonderlandApplication.class, args)));
    }

    @Bean
    ApplicationRunner startChat(ChatLoop chatLoop) {
        return arguments -> chatLoop.run();
    }
}
