package com.pairup.admin.metrics;

import com.pairup.admin.metrics.dto.AdminSystemResponse;
import com.pairup.messaging.Queues;
import com.pairup.realtime.service.WebSocketSessionRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Sức khỏe của máy chủ backend cho trang "Hệ thống" của web admin: thời gian chạy, bộ nhớ, CPU, luồng, PostgreSQL, Redis, WebSocket và thống kê yêu cầu HTTP.
 *
 * Lấy từ đâu: máy ảo Java (java.lang.management), bộ đo Micrometer (MeterRegistry: bể kết nối Hikari, thời gian yêu cầu HTTP) và hai lệnh thử thật
 * (SELECT 1, PING) để biết CSDL và Redis còn trả lời. Mọi số chỉ của MỘT máy chủ (đúng khi triển khai một bản backend) và tính từ lúc khởi động.
 * Một nguồn không đọc được thì trường đó là null (không đoán, không đổi thành 0); lệnh thử lỗi thì {@code ok = false}, không ném lỗi ra ngoài.
 */
@Service
public class AdminSystemService {

    private static final Logger log = LoggerFactory.getLogger(AdminSystemService.class);
    private static final long BYTES_PER_MB = 1024 * 1024;

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final MeterRegistry meters;
    private final WebSocketSessionRegistry sockets;
    private final AmqpAdmin rabbitAdmin;

    public AdminSystemService(JdbcTemplate jdbc, StringRedisTemplate redis, MeterRegistry meters, WebSocketSessionRegistry sockets, AmqpAdmin rabbitAdmin) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.meters = meters;
        this.sockets = sockets;
        this.rabbitAdmin = rabbitAdmin;
    }

    /**
     * Chụp sức khỏe của MỘT máy chủ backend (máy đang trả lời) tại thời điểm gọi: thời gian chạy, bộ nhớ, CPU, số luồng, PostgreSQL, Redis, WebSocket, yêu cầu HTTP.
     * Mỗi phần đo độc lập và tự bắt lỗi, nên một thành phần hỏng chỉ làm phần đó báo "không trả lời" chứ không làm cả trang lỗi.
     */
    public AdminSystemResponse system() {
        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        long max = memory.getHeapMemoryUsage().getMax();
        var os = ManagementFactory.getOperatingSystemMXBean();
        Double processCpu = null;
        Double systemCpu = null;
        if (os instanceof com.sun.management.OperatingSystemMXBean sun) {
            processCpu = fraction(sun.getProcessCpuLoad());
            systemCpu = fraction(sun.getCpuLoad());
        }
        return new AdminSystemResponse(
                ManagementFactory.getRuntimeMXBean().getUptime() / 1000,
                new AdminSystemResponse.Memory(memory.getHeapMemoryUsage().getUsed() / BYTES_PER_MB, max < 0 ? null : max / BYTES_PER_MB),
                processCpu, systemCpu, ManagementFactory.getThreadMXBean().getThreadCount(),
                database(), redis(),
                new AdminSystemResponse.Realtime(sockets.size(), sockets.onlineUsers()),
                http(), queues());
    }

    /**
     * Số việc đang chờ và số việc ở hàng thư chết của từng hàng đợi việc nền, hỏi RabbitMQ qua kênh AMQP (không cần giao diện quản trị, nên chạy được cả ở bản
     * RabbitMQ gọn không có cổng quản trị). Hàng chưa được tạo thì hai số là null. Không hỏi được RabbitMQ thì trả null cả danh sách (không làm cả trang lỗi).
     */
    private List<AdminSystemResponse.QueueInfo> queues() {
        try {
            List<AdminSystemResponse.QueueInfo> out = new ArrayList<>();
            for (String queue : Queues.ALL) {
                out.add(new AdminSystemResponse.QueueInfo(queue, messageCount(queue), messageCount(Queues.dlq(queue))));
            }
            return out;
        } catch (RuntimeException e) {
            log.warn("Trang Hệ thống: không hỏi được RabbitMQ: {}", e.toString());
            return null;
        }
    }

    private Long messageCount(String queue) {
        QueueInformation info = rabbitAdmin.getQueueInfo(queue);
        return info == null ? null : (long) info.getMessageCount();
    }

    /** Gửi câu {@code SELECT 1} và đo thời gian trả lời (ping). Lỗi thì ok = false, không ném ra ngoài. Kèm số kết nối trong nhóm HikariCP: đang dùng, rảnh, tối đa. */
    private AdminSystemResponse.Database database() {
        Long ping = null;
        boolean ok = false;
        long start = System.nanoTime();
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            ping = (System.nanoTime() - start) / 1_000_000;
            ok = true;
        } catch (RuntimeException e) {
            log.warn("Trang Hệ thống: PostgreSQL không trả lời câu thử: {}", e.toString());
        }
        return new AdminSystemResponse.Database(ok, ping, gauge("hikaricp.connections.active"), gauge("hikaricp.connections.idle"), gauge("hikaricp.connections.max"));
    }

    /** Gửi lệnh PING tới Redis và đo thời gian trả lời. Lỗi thì ok = false. Lưu ý: khi Redis ngừng hẳn thì chính API này đã trả 500 từ bộ lọc JWT (kiểm tra thu hồi token cần Redis), nên dòng này chỉ báo lỗi lúc Redis chập chờn. */
    private AdminSystemResponse.Redis redis() {
        long start = System.nanoTime();
        try {
            redis.execute((org.springframework.data.redis.core.RedisCallback<String>) connection -> connection.ping());
            return new AdminSystemResponse.Redis(true, (System.nanoTime() - start) / 1_000_000);
        } catch (RuntimeException e) {
            log.warn("Trang Hệ thống: Redis không trả lời PING: {}", e.toString());
            return new AdminSystemResponse.Redis(false, null);
        }
    }

    /** Cộng mọi bộ đo "http.server.requests" (Micrometer tách theo đường dẫn, phương thức, mã trạng thái nên có nhiều bộ). Chưa có yêu cầu nào thì avg và max là null. */
    private AdminSystemResponse.Http http() {
        long count = 0;
        long errors = 0;
        double totalMs = 0;
        double maxMs = 0;
        for (Timer t : meters.find("http.server.requests").timers()) {
            count += t.count();
            totalMs += t.totalTime(TimeUnit.MILLISECONDS);
            maxMs = Math.max(maxMs, t.max(TimeUnit.MILLISECONDS));
            if ("SERVER_ERROR".equals(t.getId().getTag("outcome"))) {
                errors += t.count();
            }
        }
        return new AdminSystemResponse.Http(count, errors, count == 0 ? null : round(totalMs / count), count == 0 ? null : round(maxMs));
    }

    /** Giá trị của một đồng hồ đo (gauge) Micrometer dạng số nguyên; không có đồng hồ đó thì null. */
    private Integer gauge(String name) {
        var g = meters.find(name).gauge();
        return g == null || Double.isNaN(g.value()) ? null : (int) g.value();
    }

    /** CPU hệ điều hành trả số âm khi không đọc được, và có thể là NaN: coi là không đo được. Đưa về khoảng 0 đến 1, làm tròn 3 chữ số. */
    private static Double fraction(double load) {
        return Double.isNaN(load) || load < 0 ? null : Math.round(Math.min(load, 1.0) * 1000) / 1000.0;
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
