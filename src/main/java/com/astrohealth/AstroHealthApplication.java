package com.astrohealth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * AstroHealth - Uzay görevlerindeki astronotlar için sağlık izleme yazılımı.
 * Çalıştırma: mvn spring-boot:run  ->  http://localhost:8080
 */
@SpringBootApplication
@EnableScheduling
public class AstroHealthApplication {
    public static void main(String[] args) {
        SpringApplication.run(AstroHealthApplication.class, args);
    }
}
