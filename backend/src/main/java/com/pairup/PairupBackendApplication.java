package com.pairup;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Điểm khởi động của backend.
 * @SpringBootApplication gộp ba việc: (1) quét package com.pairup và mọi package con để tìm các class có
 * @Service, @RestController, @Component, @Configuration... và tạo sẵn đối tượng cho chúng ("bean");
 * (2) tự cấu hình các thư viện theo thư viện có trên classpath (Postgres, Redis, Flyway, Security...);
 * (3) cho phép khai báo @Bean.
 * Vì vậy mọi code mới phải nằm TRONG package com.pairup (hoặc con của nó), nằm ngoài thì Spring không thấy.
 * Khi chạy, Flyway tự áp các file V*.sql chưa áp vào CSDL TRƯỚC khi ứng dụng nhận yêu cầu.
 */
@SpringBootApplication
public class PairupBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(PairupBackendApplication.class, args);
	}

}
