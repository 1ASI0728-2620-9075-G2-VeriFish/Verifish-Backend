package io.github.rafaviv.yakubackend.shared.infrastructure.persistence.jpa.configuration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hibernate creates a CHECK constraint with the allowed values of each string enum column, and
 * {@code ddl-auto=update} never widens it. Databases created before a sensor type was added would
 * reject the new value, so those constraints are removed. The enum is still enforced by the application.
 */
@Component
public class SensorTypeConstraintMigration implements CommandLineRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(SensorTypeConstraintMigration.class);

    private static final String[][] SENSOR_TYPE_COLUMNS = {
            {"sensor_readings", "sensor_type"},
            {"measurement_aggregates", "sensor_type"},
            {"notifications", "trigger_sensor_type"}
    };

    private final JdbcTemplate jdbcTemplate;

    public SensorTypeConstraintMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        String database = jdbcTemplate.execute((ConnectionCallback<String>) connection ->
                connection.getMetaData().getDatabaseProductName());
        if (!"PostgreSQL".equalsIgnoreCase(database)) {
            return;
        }
        for (String[] column : SENSOR_TYPE_COLUMNS) {
            // Default PostgreSQL name for a column check constraint: <table>_<column>_check
            jdbcTemplate.execute("ALTER TABLE IF EXISTS " + column[0]
                    + " DROP CONSTRAINT IF EXISTS " + column[0] + "_" + column[1] + "_check");
        }
        LOGGER.info("Sensor type constraints verified");
    }
}
