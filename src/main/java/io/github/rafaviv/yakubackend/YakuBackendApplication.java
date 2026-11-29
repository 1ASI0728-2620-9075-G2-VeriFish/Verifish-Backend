package io.github.rafaviv.yakubackend;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

@SpringBootApplication
@EnableJpaAuditing
public class YakuBackendApplication {

    public static void main(String[] args) {
        // Timestamps are stored and exposed without a zone, so they are always expressed in UTC.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(YakuBackendApplication.class, args);
    }

}
