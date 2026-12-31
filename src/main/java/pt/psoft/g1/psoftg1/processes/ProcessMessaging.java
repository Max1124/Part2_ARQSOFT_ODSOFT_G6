package pt.psoft.g1.psoftg1.processes;

import java.util.ArrayList;
import org.springframework.amqp.core.*;
import org.springframework.context.annotation.*;
import pt.psoft.g1.psoftg1.domains.DomainContext;

/** Two queues for each service: the commands that it must do, and the replies to the processes that it orchestrates. */
@Configuration @Profile("domains")
public class ProcessMessaging {
    public static final String EXCHANGE = "LMS.processes";

    public static String commands(String service) { return service + ".command.v1"; }
    public static String replies(String service) { return service + ".reply.v1"; }

    @Bean
    public Declarables processTopology() {
        var declarations = new ArrayList<Declarable>();
        var exchange = new DirectExchange(EXCHANGE);
        declarations.add(exchange);
        for (String service : DomainContext.SERVICES) {
            var commands = QueueBuilder.durable("lms." + service + ".commands.v1").build();
            var replies = QueueBuilder.durable("lms." + service + ".replies.v1").build();
            declarations.add(commands);
            declarations.add(replies);
            declarations.add(BindingBuilder.bind(commands).to(exchange).with(commands(service)));
            declarations.add(BindingBuilder.bind(replies).to(exchange).with(replies(service)));
        }
        return new Declarables(declarations);
    }
}
