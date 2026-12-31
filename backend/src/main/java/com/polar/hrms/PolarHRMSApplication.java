package com.polar.hrms;

import com.polar.hrms.config.LocalEnvLoader;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

@SpringBootApplication
public class PolarHRMSApplication {

    static {
        // pgjdbc sends the JVM default zone as the startup "TimeZone" parameter.
        // Hosts whose JVM reports the legacy Asia/Calcutta alias are rejected by
        // PostgreSQL 17, so the application pins its own runtime zone before any
        // connection is opened. This removes the need for a -Duser.timezone
        // launch flag on Windows and matches the India market requirement.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
    }

    public static void main(String[] args) {
        LocalEnvLoader.load();
        SpringApplication.run(PolarHRMSApplication.class, args);
    }
}
