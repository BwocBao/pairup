package com.pairup.messaging;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.boot.amqp.autoconfigure.RabbitTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Khai báo hạ tầng RabbitMQ. Spring (RabbitAdmin) tự tạo exchange, hàng đợi và liên kết khi kết nối tới RabbitMQ lần đầu, và tạo lại khi
 * RabbitMQ khởi động lại với ổ đĩa trống. Khai báo lại thứ đã có với CÙNG tham số thì vô hại; đổi tham số của hàng đợi đã tồn tại thì
 * RabbitMQ từ chối (phải xóa hàng đợi cũ), nên đổi cấu trúc ở đây là việc cần cân nhắc.
 *
 * Mọi hàng đợi: loại classic, durable (còn sau khi RabbitMQ khởi động lại), có hàng thư chết "{tên}.dlq". Tin gửi vào là persistent
 * (xem OutboxRelay) nên cũng còn sau khi khởi động lại. Chưa dùng quorum queue vì chỉ có một nút RabbitMQ (quorum cần từ 3 nút mới có lợi).
 */
@Configuration
public class MessagingConfig {

    private static final Logger log = LoggerFactory.getLogger(MessagingConfig.class);

    /**
     * Tin gửi vào mà không có hàng đợi nào nhận (mandatory) được RabbitMQ trả về. OutboxRelay đã nhận biết việc này qua CorrelationData và
     * ghi vào outbox_event.last_error; hàm này chỉ để Spring khỏi ghi thêm cảnh báo "no callback available" khó hiểu.
     */
    @Bean
    public RabbitTemplateCustomizer returnsLogger() {
        return template -> template.setReturnsCallback(returned ->
                log.debug("RabbitMQ trả tin không có nơi nhận: routingKey={} lý do={}", returned.getRoutingKey(), returned.getReplyText()));
    }

    @Bean
    public Declarables messagingTopology() {
        DirectExchange work = new DirectExchange(Queues.WORK_EXCHANGE, true, false);
        DirectExchange dead = new DirectExchange(Queues.DEAD_EXCHANGE, true, false);

        List<Declarable> items = new ArrayList<>();
        items.add(work);
        items.add(dead);
        for (String name : Queues.ALL) {
            String dlqName = Queues.dlq(name);
            Queue queue = QueueBuilder.durable(name)
                    .deadLetterExchange(Queues.DEAD_EXCHANGE)
                    .deadLetterRoutingKey(dlqName)
                    .build();
            Queue dlq = QueueBuilder.durable(dlqName).build();
            Binding workBinding = BindingBuilder.bind(queue).to(work).with(name);
            Binding deadBinding = BindingBuilder.bind(dlq).to(dead).with(dlqName);
            items.add(queue);
            items.add(dlq);
            items.add(workBinding);
            items.add(deadBinding);
        }
        return new Declarables(items);
    }
}
