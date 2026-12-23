package wonderland;

import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

import wonderland.engine.ChatLoop;
import wonderland.evaluation.Evaluation;
import wonderland.evaluation.ResultFiles;

@SpringBootApplication
@ConfigurationPropertiesScan
public class WonderlandApplication {

    private static final String USAGE = """
            Usage:
              ./wonderland                     start the chatbot
              ./wonderland evaluate <stage>    run one evaluation stage, for example baseline
              ./wonderland results <stage>     show the newest summary of a stage again""";

    public static void main(String[] args) {
        System.exit(SpringApplication.exit(SpringApplication.run(WonderlandApplication.class, args)));
    }

    /** An ObjectProvider builds its object only when getObject() is called. */
    @Bean
    ApplicationRunner start(
            @Value("${LOCAL_MODEL:off}") String localModel,
            @Value("${spring.ai.openai.chat.model} at ${spring.ai.openai.base-url}") String llm,
            ObjectProvider<ChatLoop> chatLoop,
            ObjectProvider<Evaluation> evaluation,
            ObjectProvider<ResultFiles> resultFiles) {
        return arguments -> {
            // Any other value would silently mean "off", and the questions would leave this computer
            if (!localModel.strip().matches("on|off")) {
                IO.println("LOCAL_MODEL has to be on or off, not " + localModel);
                return;
            }

            List<String> words = arguments.getNonOptionArgs();
            String command = words.isEmpty() ? "chat" : words.getFirst();

            if (command.equals("chat")) {
                IO.println("LLM: " + llm);
                chatLoop.getObject().run();
            } else if (command.equals("evaluate") && words.size() == 2) {
                IO.println("LLM: " + llm);
                evaluation.getObject().run(words.getLast());
            } else if (command.equals("results") && words.size() == 2) {
                resultFiles.getObject().printSummary(words.getLast());
            } else {
                IO.println(USAGE);
            }
        };
    }
}
