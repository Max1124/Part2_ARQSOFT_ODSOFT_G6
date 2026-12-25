package pt.psoft.g1.psoftg1.losssaga;

import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.*;
import org.springframework.context.annotation.*;

/** Own exchange: the standard LMS.events queues reject any message that is not an aggregate snapshot. */
@Configuration @Profile("domains")
public class SagaMessaging {
    @Bean
    public Declarables sagaTopology() {
        var declarations = new ArrayList<Declarable>();
        var exchange = new TopicExchange(SagaEvent.EXCHANGE);
        declarations.add(exchange);
        bind(declarations, exchange, "lending", List.of(SagaEvent.COPY_MARKED_LOST, SagaEvent.COPY_LOSS_FAILED,
                SagaEvent.READER_BLOCKED, SagaEvent.READER_BLOCK_FAILED));
        for (String service : List.of("books", "readers")) {
            bind(declarations, exchange, service, List.of(SagaEvent.LOAN_LOST_REPORTED, SagaEvent.LOAN_LOSS_REVERTED));
        }
        return new Declarables(declarations);
    }
    private void bind(List<Declarable> declarations, TopicExchange exchange, String service, List<String> types) {
        var queue = QueueBuilder.durable("lms." + service + ".saga.v1")
                .deadLetterExchange("LMS.dead").deadLetterRoutingKey(service).build();
        declarations.add(queue);
        for (String type : types) declarations.add(BindingBuilder.bind(queue).to(exchange).with(SagaEvent.routingKey(type)));
    }
}
