package lab.twitter.message;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;

@SpringBootApplication
public class MessageApplication {
    public static void main(String[] args) {
        new SpringApplicationBuilder(MessageApplication.class)
                .properties("spring.config.name=application,message-service")
                .run(args);
    }
}
