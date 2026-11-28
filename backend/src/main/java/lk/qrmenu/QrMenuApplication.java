package lk.qrmenu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * QR Menu SaaS backend entry point.
 *
 * Modular monolith under {@code lk.qrmenu.*}. One deployable JAR, layered per module
 * (api -> application -> domain -> infrastructure). See docs/architecture.md.
 */
@SpringBootApplication
@EnableScheduling
public class QrMenuApplication {

    public static void main(String[] args) {
        SpringApplication.run(QrMenuApplication.class, args);
    }
}
