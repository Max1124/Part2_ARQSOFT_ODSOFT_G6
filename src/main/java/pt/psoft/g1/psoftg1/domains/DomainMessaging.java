package pt.psoft.g1.psoftg1.domains;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.EnableScheduling;
import java.util.ArrayList;

@Configuration @Profile("domains") @EnableScheduling
public class DomainMessaging {
    public static final String EXCHANGE = "LMS.events";
    @Bean
    public Declarables domainTopology() {
        var declarations = new ArrayList<Declarable>();
        var exchange = new TopicExchange(EXCHANGE);
        var dead = new DirectExchange("LMS.dead");
        declarations.add(exchange); declarations.add(dead);
        for (String service : DomainContext.SERVICES) {
            var queue = QueueBuilder.durable("lms." + service + ".events.v1")
                    .deadLetterExchange(dead.getName()).deadLetterRoutingKey(service).build();
            var deadQueue = new Queue("lms." + service + ".dead.v1", true);
            declarations.add(queue); declarations.add(deadQueue);
            declarations.add(BindingBuilder.bind(deadQueue).to(dead).with(service));
            for (String owner : DomainContext.SERVICES) {
                if (!owner.equals(service)) declarations.add(BindingBuilder.bind(queue).to(exchange).with(owner + ".#"));
            }
        }
        var accounts = new DirectExchange("LMS.accounts");
        var commandQueue = QueueBuilder.durable("lms.users.accounts.v1")
                .deadLetterExchange(dead.getName()).deadLetterRoutingKey("users")
                .withArgument("x-message-ttl", 30000).build();
        declarations.add(accounts); declarations.add(commandQueue);
        declarations.add(BindingBuilder.bind(commandQueue).to(accounts).with("reader.account.v1"));
        var references = new DirectExchange("LMS.references");
        var referenceQueue = QueueBuilder.durable("lms.genres.references.v1")
                .deadLetterExchange(dead.getName()).deadLetterRoutingKey("genres")
                .withArgument("x-message-ttl", 30000).build();
        declarations.add(references); declarations.add(referenceQueue);
        declarations.add(BindingBuilder.bind(referenceQueue).to(references).with("genre.reserve.v1"));
        return new Declarables(declarations);
    }
}
