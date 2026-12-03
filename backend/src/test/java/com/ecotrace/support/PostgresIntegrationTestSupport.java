package com.ecotrace.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Lớp cha cho Integration Test (*IT.java) dùng PostgreSQL thật qua Testcontainers (mục 14).
 * Chạy bằng {@code ./mvnw verify} khi có Docker.
 * <p>
 * Một container dùng chung cho cả lần chạy (singleton), không bật/tắt theo từng lớp test: Spring giữ context
 * trong bộ nhớ đệm giữa các lớp test, nếu container bị tắt sau lớp đầu tiên thì các lớp sau kết nối vào
 * cơ sở dữ liệu đã chết và lỗi timeout. Testcontainers tự dọn container khi JVM kết thúc.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
public abstract class PostgresIntegrationTestSupport {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        if (DockerClientFactory.instance().isDockerAvailable()) {
            POSTGRES.start();
        }
    }
}
