package com.blogPlatform.III.blog.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

// sizes of the thread pools in AsyncConfig (app.async.* in application.properties)
@ConfigurationProperties("app.async")
public record AsyncProperties(Pool analytics, Pool notifications, Pool web) {

    public record Pool(int coreSize, int maxSize, int queueCapacity) {
    }
}
