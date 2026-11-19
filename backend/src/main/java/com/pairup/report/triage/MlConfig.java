package com.pairup.report.triage;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Tạo bộ gọi ml-service thật. Chỉ có người gọi khi pairup.ml.mode=http; ở mode=off bean vẫn tạo được vì không mở kết nối lúc khởi động. */
@Configuration
public class MlConfig {

    @Bean
    public MlClient mlClient(MlSettings settings, JsonMapper json) {
        return new HttpMlClient(settings, json);
    }
}
