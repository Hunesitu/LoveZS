package com.lovezs.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@Data
@ConfigurationProperties(prefix = "lovezs")
public class AppProperties {

    private Jwt jwt = new Jwt();
    private Password password = new Password();
    private Media media = new Media();
    private Cors cors = new Cors();
    private Compat compat = new Compat();
    private Pagination pagination = new Pagination();

    @Data
    public static class Jwt {
        /** Must equal Django's SIMPLE_JWT SIGNING_KEY. */
        private String secret;
        private long accessTokenMinutes = 60;
        private long refreshTokenMinutes = 10080;
    }

    @Data
    public static class Password {
        /** Django 5.2 default for PBKDF2PasswordHasher. */
        private int pbkdf2Iterations = 1_000_000;
    }

    @Data
    public static class Media {
        private String root = "./data/media";
        private String urlPrefix = "/media/";
        private String converterCommand = "";
    }

    @Data
    public static class Cors {
        private List<String> allowedOrigins = new ArrayList<>();
    }

    @Data
    public static class Compat {
        private boolean backupExportRequiresAuth = true;
        private boolean refreshOnLogin = true;
        private boolean registrationEnabled = false;
        private boolean publicReadEnabled = false;
    }

    @Data
    public static class Pagination {
        private int defaultPageSize = 20;
        private int maxPageSize = 50;
    }
}
