package com.pairup.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.common.error.ApiException;
import com.pairup.common.storage.CloudinaryImageStorage;
import com.pairup.common.storage.DisabledImageStorage;
import com.pairup.common.storage.ImageStorage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Cấu hình pairup.storage.mode chọn đúng nơi lưu ảnh (không cần CSDL hay Docker). */
class StorageSelectionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(DisabledImageStorage.class, CloudinaryImageStorage.class);

    private static final String[] CLOUDINARY_KEYS = {
            "pairup.storage.mode=cloudinary",
            "pairup.storage.cloudinary.cloud-name=demo",
            "pairup.storage.cloudinary.api-key=k",
            "pairup.storage.cloudinary.api-secret=s"};

    @Test
    @DisplayName("Không đặt gì: dùng DisabledImageStorage, app khởi động bình thường; tải/xóa ảnh trả 503 STORAGE_UNAVAILABLE")
    void defaultIsDisabled() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(ImageStorage.class).hasSingleBean(DisabledImageStorage.class);
            ImageStorage s = ctx.getBean(ImageStorage.class);
            for (Runnable call : new Runnable[] {() -> s.upload("a", new byte[1]), () -> s.delete("a")}) {
                try {
                    call.run();
                    org.junit.jupiter.api.Assertions.fail("phải ném ApiException");
                } catch (ApiException e) {
                    assertThat(e.getStatus().value()).isEqualTo(503);
                    assertThat(e.getCode()).isEqualTo("STORAGE_UNAVAILABLE");
                }
            }
        });
    }

    @Test
    @DisplayName("mode=none: cũng là DisabledImageStorage")
    void explicitNone() {
        runner.withPropertyValues("pairup.storage.mode=none").run(ctx ->
                assertThat(ctx).hasSingleBean(DisabledImageStorage.class).doesNotHaveBean(CloudinaryImageStorage.class));
    }

    @Test
    @DisplayName("mode=cloudinary kèm đủ khóa: dùng CloudinaryImageStorage (và không có bản Disabled)")
    void cloudinaryWithKeys() {
        runner.withPropertyValues(CLOUDINARY_KEYS).run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(CloudinaryImageStorage.class).doesNotHaveBean(DisabledImageStorage.class);
        });
    }

    @Test
    @DisplayName("mode=cloudinary mà thiếu khóa: app KHÔNG khởi động, báo rõ thiếu biến môi trường nào")
    void cloudinaryWithoutKeysFailsAtStartup() {
        runner.withPropertyValues("pairup.storage.mode=cloudinary").run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(ctx.getStartupFailure()).hasStackTraceContaining("CLOUDINARY_API_SECRET");
        });
    }

    @Test
    @DisplayName("mode=test (dùng trong test tích hợp): không bean thật nào được tạo, để test tự cấp kho giả")
    void testModeCreatesNoRealStorage() {
        runner.withPropertyValues("pairup.storage.mode=test").run(ctx ->
                assertThat(ctx).doesNotHaveBean(ImageStorage.class));
    }
}
